package com.imrpress.xmltopdf.parser;

import org.w3c.dom.*;
import org.xml.sax.InputSource;
import org.xml.sax.SAXException;

import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.transform.OutputKeys;
import javax.xml.transform.Transformer;
import javax.xml.transform.TransformerFactory;
import javax.xml.transform.dom.DOMSource;
import javax.xml.transform.stream.StreamResult;
import java.io.StringReader;
import java.io.StringWriter;
import java.util.*;

/**
 * JATS XML解析器 —— 将JATS Journal Publishing DTD v1.3格式的XML解析为结构化数据。
 *
 * <p>核心技巧（继承自基线代码）：通过自定义EntityResolver完全忽略DTD加载,
 * 避免网络访问超时, 同时设置SAX特性禁用所有DTD验证。</p>
 *
 * <p>解析策略：
 * <ul>
 *   <li>Front matter (期刊元数据、标题、作者、摘要、关键词) → 提取为字符串/列表</li>
 *   <li>Body (章节、段落、图片、表格、公式) → 递归解析, 保留HTML/XML结构</li>
 *   <li>Back matter (参考文献、致谢、出版说明) → 结构提取与格式化</li>
 * </ul>
 *
 * @author IMR Press XML-to-PDF Engine
 */
public class JatsParser {

    // ─── 常量: JATS元素名 ─────────────────────────────────────
    private static final String ARTICLE = "article";
    private static final String FRONT = "front";
    private static final String BODY = "body";
    private static final String BACK = "back";
    private static final String SEC = "sec";
    private static final String TITLE = "title";
    private static final String P = "p";
    private static final String FIG = "fig";
    private static final String TABLE_WRAP = "table-wrap";
    private static final String DISP_FORMULA = "disp-formula";
    private static final String INLINE_FORMULA = "inline-formula";
    private static final String REF_LIST = "ref-list";
    private static final String REF = "ref";
    private static final String ELEMENT_CITATION = "element-citation";
    private static final String MIXED_CITATION = "mixed-citation";
    private static final String ABSTRACT = "abstract";
    private static final String KWD_GROUP = "kwd-group";

    // ─── 解析器实例 ──────────────────────────────────────────
    private final DocumentBuilder documentBuilder;
    private final Transformer transformer;

    public JatsParser() throws Exception {
        // 创建DOM解析器工厂
        DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
        factory.setNamespaceAware(true);           // 保留命名空间(MathML等)
        factory.setValidating(false);
        factory.setFeature("http://xml.org/sax/features/validation", false);
        factory.setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false);
        factory.setFeature("http://xml.org/sax/features/external-general-entities", false);
        factory.setFeature("http://xml.org/sax/features/external-parameter-entities", false);

        this.documentBuilder = factory.newDocumentBuilder();
        // 核心：设置EntityResolver返回空——忽略所有DTD请求
        this.documentBuilder.setEntityResolver((publicId, systemId) ->
                new InputSource(new StringReader(""))
        );

        // XSL Transformer用于序列化节点为字符串
        this.transformer = TransformerFactory.newInstance().newTransformer();
        this.transformer.setOutputProperty(OutputKeys.OMIT_XML_DECLARATION, "yes");
        this.transformer.setOutputProperty(OutputKeys.ENCODING, "UTF-8");
    }

    // ════════════════════════════════════════════════════════════════
    //  公开接口
    // ════════════════════════════════════════════════════════════════

    /**
     * 解析JATS XML字符串, 返回结构化数据Map。
     */
    @SuppressWarnings("unchecked")
    public Map<String, Object> parse(String jatsXml) throws Exception {
        Document doc = documentBuilder.parse(new InputSource(new StringReader(jatsXml)));
        Element root = doc.getDocumentElement(); // <article>

        Map<String, Object> article = new LinkedHashMap<>();

        // 文章类型
        article.put("articleType", root.getAttribute("article-type"));

        // --- Front Matter ---
        Element front = getChildElement(root, FRONT);
        if (front != null) {
            parseJournalMeta(front, article);
            parseArticleMeta(front, article);
        }

        // --- Body ---
        Element body = getChildElement(root, BODY);
        if (body != null) {
            article.put("sections", parseSections(body));
        }

        // --- Back Matter ---
        Element back = getChildElement(root, BACK);
        if (back != null) {
            parseBackMatter(back, article);
        }

        return article;
    }

    // ════════════════════════════════════════════════════════════════
    //  Journal Meta 解析
    // ════════════════════════════════════════════════════════════════

    private void parseJournalMeta(Element front, Map<String, Object> article) {
        Element jm = getChildElement(front, "journal-meta");
        if (jm == null) return;

        // 期刊名
        Element jtg = getChildElement(jm, "journal-title-group");
        if (jtg != null) {
            article.put("journalTitle", getTextContent(jtg, "journal-title"));
            // 缩写 (publisher)
            for (Element abbr : getChildElements(jtg, "abbrev-journal-title")) {
                if ("publisher".equals(abbr.getAttribute("abbrev-type"))) {
                    article.put("journalAbbrev", abbr.getTextContent().trim());
                }
            }
        }

        // ISSN
        for (Element issn : getChildElements(jm, "issn")) {
            if ("ppub".equals(issn.getAttribute("pub-type"))) {
                article.put("issnPpub", issn.getTextContent().trim());
            } else if ("epub".equals(issn.getAttribute("pub-type"))) {
                article.put("issnEpub", issn.getTextContent().trim());
            }
        }

        // Publisher
        Element pub = getChildElement(jm, "publisher");
        if (pub != null) {
            article.put("publisherName", getTextContent(pub, "publisher-name"));
        }
    }

    // ════════════════════════════════════════════════════════════════
    //  Article Meta 解析 (标题、作者、摘要、关键词等)
    // ════════════════════════════════════════════════════════════════

    private void parseArticleMeta(Element front, Map<String, Object> article) {
        Element am = getChildElement(front, "article-meta");
        if (am == null) return;

        // DOI
        for (Element aid : getChildElements(am, "article-id")) {
            if ("doi".equals(aid.getAttribute("pub-id-type"))) {
                article.put("doi", aid.getTextContent().trim());
            }
        }

        // Article category (e.g., "Original Research", "Review")
        Element cats = getChildElement(am, "article-categories");
        if (cats != null) {
            Element sg = getChildElement(cats, "subj-group");
            if (sg != null) {
                article.put("articleCategory", getTextContent(sg, "subject"));
            }
        }

        // Title
        Element tg = getChildElement(am, "title-group");
        if (tg != null) {
            article.put("articleTitle", getTextContent(tg, "article-title"));
        }

        // Authors
        parseAuthors(am, article);

        // Affiliations — 保留<sup>等内联标签
        List<Map<String, String>> affiliations = new ArrayList<>();
        for (Element aff : getChildElements(am, "aff")) {
            Map<String, String> affMap = new LinkedHashMap<>();
            affMap.put("id", aff.getAttribute("id"));
            affMap.put("content", serializeNodeContent(aff));
            affiliations.add(affMap);
        }
        article.put("affiliations", affiliations);

        // Author notes (correspondence, equal contribution)
        Element an = getChildElement(am, "author-notes");
        if (an != null) {
            // 解析corresp: 提取文本内容, 保留email和链接
            List<Map<String, String>> correspItems = new ArrayList<>();
            for (Element corr : getChildElements(an, "corresp")) {
                Map<String, String> corrMap = new LinkedHashMap<>();
                corrMap.put("html", serializeNodeContent(corr));
                // 提取email地址
                List<String> emails = new ArrayList<>();
                for (Element emailEl : getChildElements(corr, "email")) {
                    emails.add(emailEl.getTextContent().trim());
                }
                corrMap.put("emails", String.join("; ", emails));
                correspItems.add(corrMap);
            }
            article.put("correspondence", correspItems);

            // 解析fn (如equal contribution声明)
            List<String> footnotes = new ArrayList<>();
            for (Element fn : getChildElements(an, "fn")) {
                // 提取<p>的内容, 保留内联标签
                StringBuilder fnContent = new StringBuilder();
                for (Element p : getChildElements(fn, "p")) {
                    if (fnContent.length() > 0) fnContent.append(" ");
                    fnContent.append(serializeNodeContent(p));
                }
                if (fnContent.isEmpty()) {
                    fnContent.append(serializeNodeContent(fn));
                }
                footnotes.add(fnContent.toString());
            }
            if (!footnotes.isEmpty()) {
                article.put("authorFootnotes", footnotes);
            }
        }

        // Dates
        parseDates(am, article);

        // Volume, Issue
        article.put("volume", getTextContent(am, "volume"));
        article.put("issue", getTextContent(am, "issue"));
        article.put("elocationId", getTextContent(am, "elocation-id"));

        // Permissions (copyright)
        Element perm = getChildElement(am, "permissions");
        if (perm != null) {
            article.put("copyrightStatement", getTextContent(perm, "copyright-statement"));
            article.put("copyrightYear", getTextContent(perm, "copyright-year"));

            // License
            Element license = getChildElement(perm, "license");
            if (license != null) {
                Element lp = getChildElement(license, "license-p");
                if (lp != null) {
                    article.put("licenseText", lp.getTextContent().trim());
                }
            }
        }

        // Abstract
        Element abs = getChildElement(am, ABSTRACT);
        if (abs != null) {
            article.put("abstract", parseAbstract(abs));
        }

        // Keywords
        for (Element kg : getChildElements(am, KWD_GROUP)) {
            if ("author".equals(kg.getAttribute("kwd-group-type"))) {
                List<String> keywords = new ArrayList<>();
                for (Element kwd : getChildElements(kg, "kwd")) {
                    keywords.add(kwd.getTextContent().trim());
                }
                article.put("keywords", keywords);
                break;
            }
        }

        // Funding
        Element fg = getChildElement(am, "funding-group");
        if (fg != null) {
            List<String> fundingItems = new ArrayList<>();
            for (Element ag : getChildElements(fg, "award-group")) {
                String fundingSource = getTextContent(ag, "funding-source");
                String awardId = getTextContent(ag, "award-id");
                if (fundingSource != null && !fundingSource.isEmpty()) {
                    String item = fundingSource;
                    if (awardId != null && !awardId.isEmpty()) {
                        item += " (Grant No. " + awardId + ")";
                    }
                    fundingItems.add(item);
                }
            }
            if (!fundingItems.isEmpty()) {
                article.put("funding", fundingItems);
            }
        }
    }

    /**
     * 解析作者列表, 包含姓名、所属机构标记、通讯作者标记、ORCID。
     */
    private void parseAuthors(Element am, Map<String, Object> article) {
        List<Map<String, Object>> authors = new ArrayList<>();
        List<Map<String, Object>> editors = new ArrayList<>();

        for (Element cg : getChildElements(am, "contrib-group")) {
            for (Element contrib : getChildElements(cg, "contrib")) {
                String contribType = contrib.getAttribute("contrib-type");
                Map<String, Object> person = new LinkedHashMap<>();

                // Name
                Element nameEl = getChildElement(contrib, "name");
                if (nameEl != null) {
                    person.put("surname", getTextContent(nameEl, "surname"));
                    person.put("givenNames", getTextContent(nameEl, "given-names"));
                }

                // ORCID
                for (Element cid : getChildElements(contrib, "contrib-id")) {
                    if ("orcid".equals(cid.getAttribute("contrib-id-type"))) {
                        // Extract just the ORCID ID from the URL
                        String orcid = cid.getTextContent().trim();
                        if (orcid.contains("orcid.org/")) {
                            orcid = orcid.substring(orcid.lastIndexOf('/') + 1);
                        }
                        person.put("orcid", orcid);
                    }
                }

                // Affiliation refs and correspondence ref
                List<String> affRefs = new ArrayList<>();
                boolean isCorresponding = false;
                for (Element xref : getChildElements(contrib, "xref")) {
                    String refType = xref.getAttribute("ref-type");
                    if ("aff".equals(refType)) {
                        Node supNode = getChildElement(xref, "sup");
                        if (supNode != null) {
                            affRefs.add(supNode.getTextContent().trim());
                        }
                    } else if ("corresp".equals(refType)) {
                        isCorresponding = true;
                    }
                }
                person.put("affRefs", affRefs);
                person.put("isCorresponding", isCorresponding);

                // Email
                person.put("email", getTextContent(contrib, "email"));

                // Role (for editors)
                if ("editor".equals(contribType)) {
                    person.put("role", getTextContent(contrib, "role"));
                    editors.add(person);
                } else {
                    authors.add(person);
                }
            }
        }

        article.put("authors", authors);
        if (!editors.isEmpty()) {
            article.put("editors", editors);
        }
    }

    /**
     * 解析日期信息。
     */
    private void parseDates(Element am, Map<String, Object> article) {
        // Publication dates
        for (Element pd : getChildElements(am, "pub-date")) {
            String pubType = pd.getAttribute("pub-type");
            String dateStr = formatDate(pd);
            if ("epub".equals(pubType)) {
                article.put("pubDateEpub", dateStr);
            } else if ("collection".equals(pubType)) {
                article.put("pubDateCollection", dateStr);
            }
        }

        // History dates
        Element history = getChildElement(am, "history");
        if (history != null) {
            Map<String, String> historyMap = new LinkedHashMap<>();
            for (Element date : getChildElements(history, "date")) {
                String dateType = date.getAttribute("date-type");
                historyMap.put(dateType, formatDate(date));
            }
            article.put("history", historyMap);
        }
    }

    // ════════════════════════════════════════════════════════════════
    //  Abstract 解析
    // ════════════════════════════════════════════════════════════════

    /**
     * 解析摘要。支持:
     * <ul>
     *   <li>结构化摘要 (含 &lt;sec&gt;&lt;title&gt;Background:&lt;/title&gt;&lt;p&gt;...)</li>
     *   <li>非结构化摘要 (直接含 &lt;p&gt;...&lt;/p&gt;)</li>
     * </ul>
     */
    private Map<String, Object> parseAbstract(Element abs) {
        Map<String, Object> result = new LinkedHashMap<>();

        List<Element> secs = getChildElements(abs, SEC);
        if (!secs.isEmpty()) {
            // 结构化摘要
            result.put("type", "structured");
            List<Map<String, String>> sections = new ArrayList<>();
            for (Element sec : secs) {
                Map<String, String> secMap = new LinkedHashMap<>();
                secMap.put("title", getTextContent(sec, TITLE));
                // 将<p>内容序列化, 保留内联标签(italic, bold等)
                StringBuilder content = new StringBuilder();
                for (Element p : getChildElements(sec, P)) {
                    if (content.length() > 0) content.append(" ");
                    content.append(serializeNodeContent(p));
                }
                secMap.put("content", content.toString());
                sections.add(secMap);
            }
            result.put("sections", sections);
        } else {
            // 非结构化摘要
            result.put("type", "unstructured");
            List<String> paragraphs = new ArrayList<>();
            for (Element p : getChildElements(abs, P)) {
                paragraphs.add(serializeNodeContent(p));
            }
            result.put("paragraphs", paragraphs);
        }

        return result;
    }

    // ════════════════════════════════════════════════════════════════
    //  Body / Section 递归解析
    // ════════════════════════════════════════════════════════════════

    /**
     * 递归解析body中的章节结构。
     * 每层章节包含: id, title, 内容段落/图片/表格/公式, 子章节。
     */
    @SuppressWarnings("unchecked")
    private List<Map<String, Object>> parseSections(Element parent) {
        List<Map<String, Object>> sections = new ArrayList<>();

        for (Element child : getChildElements(parent)) {
            String tag = child.getLocalName();
            if (SEC.equals(tag)) {
                Map<String, Object> sec = new LinkedHashMap<>();
                sec.put("id", child.getAttribute("id"));
                sec.put("title", getTextContent(child, TITLE));

                // 解析该章节内的所有内容元素
                List<Map<String, Object>> content = parseBodyContent(child);
                sec.put("content", content);

                // 子章节递归
                List<Map<String, Object>> subSections = parseSections(child);
                if (!subSections.isEmpty()) {
                    sec.put("subSections", subSections);
                }

                sections.add(sec);
            }
        }

        return sections;
    }

    /**
     * 解析body/section中的内容元素 (段落、图片、表格、公式、列表等)。
     */
    private List<Map<String, Object>> parseBodyContent(Element parent) {
        List<Map<String, Object>> content = new ArrayList<>();

        for (Element child : getChildElements(parent)) {
            String tag = child.getLocalName();

            if (P.equals(tag)) {
                Map<String, Object> para = new LinkedHashMap<>();
                para.put("type", "paragraph");
                para.put("id", child.getAttribute("id"));
                para.put("html", serializeNodeContent(child));
                content.add(para);

            } else if (FIG.equals(tag)) {
                Map<String, Object> fig = parseFigure(child);
                content.add(fig);

            } else if (TABLE_WRAP.equals(tag)) {
                Map<String, Object> table = parseTable(child);
                content.add(table);

            } else if (DISP_FORMULA.equals(tag)) {
                Map<String, Object> formula = parseDisplayFormula(child);
                content.add(formula);

            } else if ("list".equals(tag)) {
                Map<String, Object> list = parseList(child);
                content.add(list);

            } else if ("blockquote".equals(tag) || "disp-quote".equals(tag)) {
                Map<String, Object> quote = new LinkedHashMap<>();
                quote.put("type", "blockquote");
                StringBuilder sb = new StringBuilder();
                for (Element p : getChildElements(child, P)) {
                    sb.append("<p>").append(serializeNodeContent(p)).append("</p>");
                }
                quote.put("html", sb.toString());
                content.add(quote);
            }
        }

        return content;
    }

    /**
     * 解析图片元素。
     */
    private Map<String, Object> parseFigure(Element fig) {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("type", "figure");
        result.put("id", fig.getAttribute("id"));
        result.put("position", fig.getAttribute("position"));
        result.put("label", getTextContent(fig, "label"));

        // Caption
        Element caption = getChildElement(fig, "caption");
        if (caption != null) {
            Element captionP = getChildElement(caption, P);
            if (captionP != null) {
                result.put("captionHtml", serializeNodeContent(captionP));
            }
        }

        // Graphic reference
        Element graphic = getChildElement(fig, "graphic");
        if (graphic != null) {
            String href = graphic.getAttributeNS("http://www.w3.org/1999/xlink", "href");
            result.put("graphicHref", href);
        }

        return result;
    }

    /**
     * 解析表格元素, 保留内联样式(三线表边框等)。
     */
    private Map<String, Object> parseTable(Element tableWrap) {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("type", "table");
        result.put("id", tableWrap.getAttribute("id"));
        result.put("position", tableWrap.getAttribute("position"));
        result.put("label", getTextContent(tableWrap, "label"));

        // Caption
        Element caption = getChildElement(tableWrap, "caption");
        if (caption != null) {
            Element captionP = getChildElement(caption, P);
            if (captionP != null) {
                result.put("captionHtml", serializeNodeContent(captionP));
            }
        }

        // Table element - 序列化整个<table>元素, 保留内联样式
        Element table = getChildElement(tableWrap, "table");
        if (table != null) {
            result.put("tableHtml", serializeNode(table));
        }

        // Table footnotes
        Element foot = getChildElement(tableWrap, "table-wrap-foot");
        if (foot != null) {
            List<String> footnotes = new ArrayList<>();
            for (Element fn : getChildElements(foot, "fn")) {
                Element fnP = getChildElement(fn, P);
                if (fnP != null) {
                    footnotes.add(serializeNodeContent(fnP));
                }
            }
            if (!footnotes.isEmpty()) {
                result.put("footnotes", footnotes);
            }
        }

        return result;
    }

    /**
     * 解析展示公式 (display formula)。
     */
    private Map<String, Object> parseDisplayFormula(Element formula) {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("type", "display-formula");
        result.put("id", formula.getAttribute("id"));
        result.put("label", getTextContent(formula, "label"));

        // MathML content - 序列化完整的MathML
        Element math = getChildElementNS(formula, "http://www.w3.org/1998/Math/MathML", "math");
        if (math == null) {
            // Try without namespace
            math = getChildElement(formula, "math");
        }
        if (math != null) {
            result.put("mathml", serializeNode(math));
        }

        // LaTeX fallback (from annotation)
        if (math != null) {
            Element semantics = getChildElement(math, "semantics");
            if (semantics != null) {
                for (Element ann : getChildElements(semantics, "annotation")) {
                    if ("application/x-tex".equals(ann.getAttribute("encoding"))) {
                        result.put("latex", ann.getTextContent().trim());
                    }
                }
            }
        }

        return result;
    }

    /**
     * 解析列表。
     */
    private Map<String, Object> parseList(Element list) {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("type", "list");
        result.put("listType", list.getAttribute("list-type")); // "bullet", "order", etc.

        List<String> items = new ArrayList<>();
        for (Element item : getChildElements(list, "list-item")) {
            StringBuilder sb = new StringBuilder();
            for (Element p : getChildElements(item, P)) {
                if (sb.length() > 0) sb.append(" ");
                sb.append(serializeNodeContent(p));
            }
            items.add(sb.toString());
        }
        result.put("items", items);

        return result;
    }

    // ════════════════════════════════════════════════════════════════
    //  Back Matter 解析 (参考文献等)
    // ════════════════════════════════════════════════════════════════

    private void parseBackMatter(Element back, Map<String, Object> article) {
        // 把back中的非ref-list内容也解析出来

        // Acknowledgments
        Element ack = getChildElement(back, "ack");
        if (ack != null) {
            List<String> ackParas = new ArrayList<>();
            for (Element p : getChildElements(ack, P)) {
                ackParas.add(serializeNodeContent(p));
            }
            article.put("acknowledgments", ackParas);
        }

        // Author Contributions
        List<String> contribs = parseBackSection(back, "author-contributions");
        if (contribs != null) article.put("authorContributions", contribs);

        // Data Availability
        List<String> dataAvail = parseBackSection(back, "data-availability");
        if (dataAvail != null) article.put("dataAvailability", dataAvail);

        // Conflicts of Interest
        List<String> conflicts = parseBackSection(back, "conflicts");
        if (conflicts != null) article.put("conflictsOfInterest", conflicts);

        // Supplementary Material
        Element suppl = getChildElement(back, "supplementary-material");
        if (suppl != null) {
            List<String> supplParas = new ArrayList<>();
            for (Element p : getChildElements(suppl, P)) {
                supplParas.add(serializeNodeContent(p));
            }
            if (!supplParas.isEmpty()) {
                article.put("supplementaryMaterial", supplParas);
            }
        }

        // Glossary / Abbreviations
        Element glossary = getChildElement(back, "glossary");
        if (glossary != null) {
            List<String> glossaryParas = new ArrayList<>();
            for (Element p : getChildElements(glossary, P)) {
                glossaryParas.add(serializeNodeContent(p));
            }
            article.put("glossaryTitle", getTextContent(glossary, TITLE));
            article.put("glossaryContent", glossaryParas);
        }

        // Footnote group (Publisher's Note等)
        Element fnGroup = getChildElement(back, "fn-group");
        if (fnGroup != null) {
            List<String> backFootnotes = new ArrayList<>();
            for (Element fn : getChildElements(fnGroup, "fn")) {
                Element fnP = getChildElement(fn, P);
                if (fnP != null) {
                    backFootnotes.add(serializeNodeContent(fnP));
                }
            }
            if (!backFootnotes.isEmpty()) {
                article.put("backFootnotes", backFootnotes);
            }
        }

        // References
        Element refList = getChildElement(back, REF_LIST);
        if (refList != null) {
            article.put("references", parseReferences(refList));
        }
    }

    private List<String> parseBackSection(Element back, String elementName) {
        Element el = getChildElement(back, elementName);
        if (el == null) return null;
        List<String> paras = new ArrayList<>();
        for (Element p : getChildElements(el, P)) {
            paras.add(serializeNodeContent(p));
        }
        return paras.isEmpty() ? null : paras;
    }

    /**
     * 解析参考文献列表。支持element-citation和mixed-citation两种格式。
     * 输出格式: Vancouver编号风格 (作者. 标题. 期刊. 年;卷(期):页码.)
     */
    private List<Map<String, String>> parseReferences(Element refList) {
        List<Map<String, String>> references = new ArrayList<>();

        for (Element ref : getChildElements(refList, REF)) {
            Map<String, String> refData = new LinkedHashMap<>();
            refData.put("id", ref.getAttribute("id"));
            refData.put("label", getTextContent(ref, "label"));

            // 尝试element-citation
            Element ec = getChildElement(ref, ELEMENT_CITATION);
            if (ec != null) {
                refData.put("formatted", formatElementCitation(ec));
                refData.put("doi", extractDoi(ec));
                references.add(refData);
                continue;
            }

            // 尝试mixed-citation
            Element mc = getChildElement(ref, MIXED_CITATION);
            if (mc != null) {
                refData.put("formatted", mc.getTextContent().trim());
                references.add(refData);
                continue;
            }

            // 没有citation内容
            refData.put("formatted", ref.getTextContent().trim());
            references.add(refData);
        }

        return references;
    }

    /**
     * 格式化element-citation为Vancouver风格。
     * 格式: 作者. 文章标题. 期刊名. 年; 卷(期): 起始页-结束页.
     */
    private String formatElementCitation(Element ec) {
        StringBuilder sb = new StringBuilder();
        String pubType = ec.getAttribute("publication-type");

        // Authors
        for (Element pg : getChildElements(ec, "person-group")) {
            if ("author".equals(pg.getAttribute("person-group-type"))) {
                List<String> authorNames = new ArrayList<>();
                for (Element name : getChildElements(pg, "name")) {
                    String surname = getTextContent(name, "surname");
                    String givenNames = getTextContent(name, "given-names");
                    if (surname != null) {
                        // 缩写: 姓 + 名首字母
                        StringBuilder abbr = new StringBuilder(surname);
                        if (givenNames != null) {
                            for (String part : givenNames.split("\\s+")) {
                                if (!part.isEmpty()) {
                                    abbr.append(" ").append(part.charAt(0));
                                }
                            }
                        }
                        authorNames.add(abbr.toString());
                    }
                }
                if (!authorNames.isEmpty()) {
                    sb.append(String.join(", ", authorNames));
                    sb.append(". ");
                }
            }
        }

        // Article title (for journal articles)
        if ("journal".equals(pubType) || pubType == null) {
            String articleTitle = getTextContent(ec, "article-title");
            if (articleTitle != null && !articleTitle.isEmpty()) {
                sb.append(articleTitle);
                if (!articleTitle.endsWith(".")) sb.append(".");
                sb.append(" ");
            }

            // Journal name
            String source = getTextContent(ec, "source");
            if (source != null && !source.isEmpty()) {
                sb.append("<i>").append(source).append("</i>. ");
            }
        }

        // Year
        String year = getTextContent(ec, "year");
        if (year != null) {
            sb.append(year);
        }

        // Volume
        String volume = getTextContent(ec, "volume");
        if (volume != null && !volume.isEmpty()) {
            sb.append("; ").append(volume);
        }

        // Issue
        String issue = getTextContent(ec, "issue");
        if (issue != null && !issue.isEmpty()) {
            sb.append("(").append(issue).append(")");
        }

        // Pages
        String fpage = getTextContent(ec, "fpage");
        String lpage = getTextContent(ec, "lpage");
        if (fpage != null && !fpage.isEmpty()) {
            sb.append(": ").append(fpage);
            if (lpage != null && !lpage.isEmpty()) {
                sb.append("-").append(lpage);
            }
        }
        sb.append(".");

        return sb.toString();
    }

    private String extractDoi(Element ec) {
        for (Element el : getChildElements(ec, "ext-link")) {
            if ("uri".equals(el.getAttribute("ext-link-type"))) {
                String href = el.getAttributeNS("http://www.w3.org/1999/xlink", "href");
                if (href != null && href.contains("doi.org")) {
                    return href;
                }
            }
        }
        // Also try pub-id
        for (Element pid : getChildElements(ec, "pub-id")) {
            if ("doi".equals(pid.getAttribute("pub-id-type"))) {
                return "https://doi.org/" + pid.getTextContent().trim();
            }
        }
        return null;
    }

    // ════════════════════════════════════════════════════════════════
    //  DOM 工具方法
    // ════════════════════════════════════════════════════════════════

    /**
     * 获取指定标签名的直接子元素。
     */
    private Element getChildElement(Element parent, String localName) {
        NodeList children = parent.getChildNodes();
        for (int i = 0; i < children.getLength(); i++) {
            Node child = children.item(i);
            if (child.getNodeType() == Node.ELEMENT_NODE) {
                Element el = (Element) child;
                if (localName.equals(el.getLocalName()) || localName.equals(el.getTagName())) {
                    return el;
                }
            }
        }
        return null;
    }

    /**
     * 获取指定命名空间+标签名的直接子元素。
     */
    private Element getChildElementNS(Element parent, String nsURI, String localName) {
        NodeList children = parent.getChildNodes();
        for (int i = 0; i < children.getLength(); i++) {
            Node child = children.item(i);
            if (child.getNodeType() == Node.ELEMENT_NODE) {
                Element el = (Element) child;
                if (localName.equals(el.getLocalName()) && nsURI.equals(el.getNamespaceURI())) {
                    return el;
                }
            }
        }
        return null;
    }

    /**
     * 获取所有指定标签名的直接子元素。
     */
    private List<Element> getChildElements(Element parent, String localName) {
        List<Element> result = new ArrayList<>();
        NodeList children = parent.getChildNodes();
        for (int i = 0; i < children.getLength(); i++) {
            Node child = children.item(i);
            if (child.getNodeType() == Node.ELEMENT_NODE) {
                Element el = (Element) child;
                if (localName.equals(el.getLocalName()) || localName.equals(el.getTagName())) {
                    result.add(el);
                }
            }
        }
        return result;
    }

    /**
     * 获取父元素下所有直接子元素 (不按标签名筛选)。
     */
    private List<Element> getChildElements(Element parent) {
        List<Element> result = new ArrayList<>();
        NodeList children = parent.getChildNodes();
        for (int i = 0; i < children.getLength(); i++) {
            Node child = children.item(i);
            if (child.getNodeType() == Node.ELEMENT_NODE) {
                result.add((Element) child);
            }
        }
        return result;
    }

    /**
     * 获取指定子元素的文本内容 (首个子元素匹配)。
     */
    private String getTextContent(Element parent, String childLocalName) {
        Element child = getChildElement(parent, childLocalName);
        if (child == null) return null;
        return child.getTextContent().trim();
    }

    /**
     * 将DOM节点序列化为XML字符串。
     */
    private String serializeNode(Node node) {
        try {
            StringWriter sw = new StringWriter();
            transformer.transform(new DOMSource(node), new StreamResult(sw));
            return sw.toString();
        } catch (Exception e) {
            return node.getTextContent();
        }
    }

    /**
     * 序列化节点内容——返回内部HTML (不带外层元素标签)。
     * 用于保留段落内的内联格式标签 (italic, bold, sup, sub, xref, ext-link, inline-formula等)。
     */
    private String serializeNodeContent(Node node) {
        StringBuilder sb = new StringBuilder();
        NodeList children = node.getChildNodes();
        for (int i = 0; i < children.getLength(); i++) {
            Node child = children.item(i);
            if (child.getNodeType() == Node.TEXT_NODE) {
                sb.append(escapeHtml(child.getTextContent()));
            } else if (child.getNodeType() == Node.ELEMENT_NODE) {
                Element el = (Element) child;
                String tag = el.getLocalName();
                String ns = el.getNamespaceURI();

                // MathML pass-through
                if ("math".equals(tag) && "http://www.w3.org/1998/Math/MathML".equals(ns)) {
                    sb.append(serializeNode(el));
                }
                // Inline formula → pass through MathML
                else if (INLINE_FORMULA.equals(tag)) {
                    Element math = getChildElementNS(el, "http://www.w3.org/1998/Math/MathML", "math");
                    if (math == null) math = getChildElement(el, "math");
                    if (math != null) {
                        sb.append(serializeNode(math));
                    } else {
                        sb.append(serializeNodeContent(el));
                    }
                }
                // Bold
                else if ("bold".equals(tag) || "b".equals(tag)) {
                    sb.append("<b>").append(serializeNodeContent(el)).append("</b>");
                }
                // Italic
                else if ("italic".equals(tag) || "i".equals(tag) || "em".equals(tag)) {
                    sb.append("<i>").append(serializeNodeContent(el)).append("</i>");
                }
                // Superscript
                else if ("sup".equals(tag)) {
                    sb.append("<sup>").append(serializeNodeContent(el)).append("</sup>");
                }
                // Subscript
                else if ("sub".equals(tag)) {
                    sb.append("<sub>").append(serializeNodeContent(el)).append("</sub>");
                }
                // Underline
                else if ("underline".equals(tag) || "u".equals(tag)) {
                    sb.append("<u>").append(serializeNodeContent(el)).append("</u>");
                }
                // Small caps
                else if ("sc".equals(tag)) {
                    sb.append("<span class=\"sc\">").append(serializeNodeContent(el)).append("</span>");
                }
                // Cross-reference
                else if ("xref".equals(tag)) {
                    String refType = el.getAttribute("ref-type");
                    String rid = el.getAttribute("rid");
                    String cssClass = "xref";
                    if ("bibr".equals(refType)) cssClass = "xref xref-bibr";
                    else if ("fig".equals(refType)) cssClass = "xref xref-fig";
                    else if ("table".equals(refType)) cssClass = "xref xref-table";
                    sb.append("<a class=\"").append(cssClass).append("\" href=\"#").append(rid).append("\">");
                    sb.append(serializeNodeContent(el));
                    sb.append("</a>");
                }
                // External link
                else if ("ext-link".equals(tag)) {
                    String href = el.getAttributeNS("http://www.w3.org/1999/xlink", "href");
                    if (href == null) href = el.getAttribute("xlink:href");
                    if (href == null) href = "#";
                    sb.append("<a href=\"").append(escapeAttr(href)).append("\">");
                    sb.append(serializeNodeContent(el));
                    sb.append("</a>");
                }
                // Named content
                else if ("named-content".equals(tag)) {
                    sb.append(serializeNodeContent(el));
                }
                // Break
                else if ("break".equals(tag)) {
                    sb.append("<br/>");
                }
                // Monospace / code
                else if ("monospace".equals(tag) || "code".equals(tag) || "tt".equals(tag)) {
                    sb.append("<code>").append(serializeNodeContent(el)).append("</code>");
                }
                // Strikethrough
                else if ("strike".equals(tag) || "s".equals(tag)) {
                    sb.append("<s>").append(serializeNodeContent(el)).append("</s>");
                }
                // Other elements: just pass through text content
                else {
                    sb.append(serializeNodeContent(el));
                }
            }
        }
        return sb.toString();
    }

    private String escapeHtml(String text) {
        return text
                .replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;");
    }

    private String escapeAttr(String text) {
        return text
                .replace("&", "&amp;")
                .replace("\"", "&quot;")
                .replace("<", "&lt;")
                .replace(">", "&gt;");
    }

    /**
     * 格式化日期: 从 day/month/year 子元素组合日期字符串。
     */
    private String formatDate(Element dateEl) {
        String day = getTextContent(dateEl, "day");
        String month = getTextContent(dateEl, "month");
        String year = getTextContent(dateEl, "year");

        StringBuilder sb = new StringBuilder();
        if (day != null && !day.isEmpty()) {
            sb.append(day).append(" ");
        }
        if (month != null && !month.isEmpty()) {
            // Convert numeric month to name
            try {
                int m = Integer.parseInt(month);
                String[] months = {"January", "February", "March", "April", "May", "June",
                        "July", "August", "September", "October", "November", "December"};
                if (m >= 1 && m <= 12) {
                    sb.append(months[m - 1]).append(" ");
                } else {
                    sb.append(month).append(" ");
                }
            } catch (NumberFormatException e) {
                sb.append(month).append(" ");
            }
        }
        if (year != null && !year.isEmpty()) {
            sb.append(year);
        }
        return sb.toString().trim();
    }
}
