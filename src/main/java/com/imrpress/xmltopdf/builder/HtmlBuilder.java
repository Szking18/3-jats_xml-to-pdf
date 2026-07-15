package com.imrpress.xmltopdf.builder;

import java.util.List;
import java.util.Map;

/**
 * HTML构建器 —— 将JATS解析后的结构化数据构建为完整的HTML文档。
 *
 * <p>生成的HTML结构与样例调试HTML (初始文件_debug.html) 保持一致,
 * 确保CSS样式正确匹配。关键结构：</p>
 * <pre>
 *   &lt;div class="article-front"&gt; ... front matter ... &lt;/div&gt;
 *   &lt;div class="article-body"&gt; ... two-column content ... &lt;/div&gt;
 *   &lt;div class="article-back"&gt; ... references ... &lt;/div&gt;
 * </pre>
 *
 * <p>MathML元素原样保留, 由OpenHTMLtoPDF的MathMLDrawer渲染。</p>
 *
 * @author IMR Press XML-to-PDF Engine
 */
public class HtmlBuilder {

    private final Map<String, Object> article;
    private final String cssContent;

    public HtmlBuilder(Map<String, Object> article, String cssContent) {
        this.article = article;
        this.cssContent = cssContent;
    }

    /**
     * 构建完整的HTML文档。
     */
    public String build() {
        StringBuilder html = new StringBuilder();

        // DOCTYPE + HTML head
        html.append("<!DOCTYPE html>\n");
        html.append("<html lang=\"en\">\n");
        html.append("<head>\n");
        html.append("<meta charset=\"UTF-8\">\n");
        html.append("<title>").append(esc(getArticleTitle())).append("</title>\n");

        // Embedded CSS
        html.append("<style type=\"text/css\">\n");
        html.append(cssContent);
        html.append("\n</style>\n");

        html.append("</head>\n");
        html.append("<body>\n");

        // ─── Front Matter ──────────────────────────────────────
        buildFrontMatter(html);

        // ─── Body (two-column) ─────────────────────────────────
        buildBody(html);

        // ─── Back Matter ───────────────────────────────────────
        buildBackMatter(html);

        // ─── Running header element (放在末尾, running()生效则移到页眉) ──
        html.append("<div id=\"header-running\">")
            .append(esc(getJournalAbbrev()))
            .append("</div>\n");

        html.append("</body>\n");
        html.append("</html>");

        return html.toString();
    }

    // ════════════════════════════════════════════════════════════════
    //  Front Matter
    // ════════════════════════════════════════════════════════════════

    @SuppressWarnings("unchecked")
    private void buildFrontMatter(StringBuilder html) {
        html.append("<div class=\"article-front\">\n");

        // Journal citation line
        buildJournalMeta(html);

        // Article type badge
        String category = str(article.get("articleCategory"));
        if (!category.isEmpty()) {
            html.append("<div class=\"article-type\">").append(esc(category)).append("</div>\n");
        }

        // Title
        String title = str(article.get("articleTitle"));
        html.append("<h1 class=\"article-title\">").append(esc(title)).append("</h1>\n");

        // Authors
        buildAuthors(html);

        // Affiliations
        buildAffiliations(html);

        // Correspondence
        List<?> correspRaw = (List<?>) article.get("correspondence");
        if (correspRaw != null && !correspRaw.isEmpty()) {
            html.append("<div class=\"correspondence\">\n");
            for (Object item : correspRaw) {
                if (item instanceof Map) {
                    @SuppressWarnings("unchecked")
                    Map<String, String> corrMap = (Map<String, String>) item;
                    String corrHtml = corrMap.get("html");
                    if (corrHtml != null && !corrHtml.isEmpty()) {
                        html.append("<p>").append(corrHtml).append("</p>\n");
                    }
                } else {
                    html.append("<p>").append(item.toString()).append("</p>\n");
                }
            }
            html.append("</div>\n");
        }

        // Author footnotes (equal contribution etc.)
        List<String> footnotes = (List<String>) article.get("authorFootnotes");
        if (footnotes != null && !footnotes.isEmpty()) {
            html.append("<div class=\"author-footnotes\">\n");
            for (String fn : footnotes) {
                html.append("<p>").append(fn).append("</p>\n");
            }
            html.append("</div>\n");
        }

        // Editors
        List<Map<String, Object>> editors = (List<Map<String, Object>>) article.get("editors");
        if (editors != null && !editors.isEmpty()) {
            html.append("<div class=\"editors\">\n");
            for (Map<String, Object> ed : editors) {
                html.append("<p><strong>").append(esc(str(ed.get("role")))).append(":</strong> ");
                html.append(esc(buildFullName(ed))).append("</p>\n");
            }
            html.append("</div>\n");
        }

        // History
        Map<String, String> history = (Map<String, String>) article.get("history");
        if (history != null && !history.isEmpty()) {
            html.append("<div class=\"history\">\n");
            if (history.containsKey("received")) {
                html.append("<p>Received: ").append(esc(history.get("received"))).append("</p>\n");
            }
            if (history.containsKey("rev-recd")) {
                html.append("<p>Revised: ").append(esc(history.get("rev-recd"))).append("</p>\n");
            }
            if (history.containsKey("accepted")) {
                html.append("<p>Accepted: ").append(esc(history.get("accepted"))).append("</p>\n");
            }
            if (history.containsKey("published")) {
                html.append("<p>Published: ").append(esc(history.get("published"))).append("</p>\n");
            }
            html.append("</div>\n");
        }

        // Copyright
        String copyright = str(article.get("copyrightStatement"));
        String licenseText = str(article.get("licenseText"));
        if (!copyright.isEmpty() || !licenseText.isEmpty()) {
            html.append("<div class=\"copyright\">\n");
            if (!copyright.isEmpty()) {
                html.append("<p>").append(esc(copyright)).append("</p>\n");
            }
            if (!licenseText.isEmpty()) {
                html.append("<p>").append(licenseText).append("</p>\n");
            }
            html.append("</div>\n");
        }

        // Abstract
        buildAbstract(html);

        // Keywords
        buildKeywords(html);

        html.append("</div>\n"); // .article-front
    }

    @SuppressWarnings("unchecked")
    private void buildJournalMeta(StringBuilder html) {
        String journalTitle = str(article.get("journalTitle"));
        String journalAbbrev = str(article.get("journalAbbrev"));
        String doi = str(article.get("doi"));
        String volume = str(article.get("volume"));
        String issue = str(article.get("issue"));
        String pubDate = str(article.get("pubDateEpub"));
        if (pubDate.isEmpty()) pubDate = str(article.get("pubDateCollection"));
        String elocationId = str(article.get("elocationId"));

        if (journalTitle.isEmpty()) return;

        html.append("<div class=\"journal-meta\">\n");
        html.append("<p class=\"journal-citation\">\n");

        // e.g., "Rev. Cardiovasc. Med. 2026; 27(6): 46777"
        StringBuilder citation = new StringBuilder();
        if (!journalAbbrev.isEmpty()) {
            citation.append("<i>").append(esc(journalAbbrev)).append("</i>");
        } else {
            citation.append("<i>").append(esc(journalTitle)).append("</i>");
        }

        if (!pubDate.isEmpty()) {
            // Extract just the year
            String year = pubDate.replaceAll(".*?(\\d{4}).*", "$1");
            citation.append(" ").append(year);
        }
        if (!volume.isEmpty()) {
            citation.append("; ").append(volume);
        }
        if (!issue.isEmpty()) {
            citation.append("(").append(issue).append(")");
        }
        if (!elocationId.isEmpty()) {
            citation.append(": ").append(elocationId);
        }

        html.append(citation.toString());

        if (!doi.isEmpty()) {
            html.append("<br><span class=\"doi\">https://doi.org/").append(esc(doi)).append("</span>");
        }

        html.append("\n</p>\n");
        html.append("</div>\n");
    }

    @SuppressWarnings("unchecked")
    private void buildAuthors(StringBuilder html) {
        List<Map<String, Object>> authors = (List<Map<String, Object>>) article.get("authors");
        if (authors == null || authors.isEmpty()) return;

        html.append("<div class=\"authors\">\n");
        for (int i = 0; i < authors.size(); i++) {
            Map<String, Object> author = authors.get(i);
            if (i > 0) html.append(", ");

            html.append("<span class=\"author-name\">");
            html.append(esc(buildFullName(author)));

            // Affiliation superscripts
            List<String> affRefs = (List<String>) author.get("affRefs");
            if (affRefs != null && !affRefs.isEmpty()) {
                for (String ref : affRefs) {
                    html.append("<sup>").append(esc(ref)).append("</sup>");
                }
            }

            // Correspondence marker
            if (Boolean.TRUE.equals(author.get("isCorresponding"))) {
                html.append("<sup>*</sup>");
            }

            html.append("</span>");
        }
        html.append("\n</div>\n");
    }

    @SuppressWarnings("unchecked")
    private void buildAffiliations(StringBuilder html) {
        List<Map<String, String>> affiliations = (List<Map<String, String>>) article.get("affiliations");
        if (affiliations == null || affiliations.isEmpty()) return;

        html.append("<div class=\"affiliations\">\n");
        for (Map<String, String> aff : affiliations) {
            html.append("<p class=\"aff\">").append(aff.get("content")).append("</p>\n");
        }
        html.append("</div>\n");
    }

    @SuppressWarnings("unchecked")
    private void buildAbstract(StringBuilder html) {
        Map<String, Object> abs = (Map<String, Object>) article.get("abstract");
        if (abs == null) return;

        html.append("<div class=\"abstract\">\n");
        html.append("<h2>Abstract</h2>\n");

        String type = str(abs.get("type"));
        if ("structured".equals(type)) {
            List<Map<String, String>> sections = (List<Map<String, String>>) abs.get("sections");
            if (sections != null) {
                for (Map<String, String> sec : sections) {
                    String secTitle = sec.get("title");
                    String content = sec.get("content");
                    if (secTitle != null && !secTitle.isEmpty()) {
                        html.append("<h3>").append(esc(secTitle)).append("</h3>\n");
                    }
                    if (content != null && !content.isEmpty()) {
                        html.append("<p>").append(content).append("</p>\n");
                    }
                }
            }
        } else {
            List<String> paragraphs = (List<String>) abs.get("paragraphs");
            if (paragraphs != null) {
                for (String p : paragraphs) {
                    html.append("<p>").append(p).append("</p>\n");
                }
            }
        }

        html.append("</div>\n");
    }

    @SuppressWarnings("unchecked")
    private void buildKeywords(StringBuilder html) {
        List<String> keywords = (List<String>) article.get("keywords");
        if (keywords == null || keywords.isEmpty()) return;

        html.append("<div class=\"keywords\">\n");
        html.append("<p><strong>Keywords: </strong>");
        html.append(esc(String.join("; ", keywords)));
        html.append("</p>\n");
        html.append("</div>\n");
    }

    // ════════════════════════════════════════════════════════════════
    //  Body (Two-Column)
    // ════════════════════════════════════════════════════════════════

    @SuppressWarnings("unchecked")
    private void buildBody(StringBuilder html) {
        List<Map<String, Object>> sections = (List<Map<String, Object>>) article.get("sections");
        if (sections == null || sections.isEmpty()) return;

        html.append("<div class=\"article-body\">\n");
        for (Map<String, Object> section : sections) {
            buildSection(html, section, 1);
        }
        html.append("</div>\n"); // .article-body
    }

    @SuppressWarnings("unchecked")
    private void buildSection(StringBuilder html, Map<String, Object> section, int level) {
        String title = str(section.get("title"));
        String id = str(section.get("id"));

        // CSS class by nesting level
        String cssClass;
        String headingTag;
        switch (level) {
            case 1:
                cssClass = "section-title";
                headingTag = "h2";
                break;
            case 2:
                cssClass = "subsection-title";
                headingTag = "h3";
                break;
            case 3:
                cssClass = "subsubsection-title";
                headingTag = "h4";
                break;
            default:
                cssClass = "subsubsubsection-title";
                headingTag = "h5";
                break;
        }

        // Section heading
        html.append("<").append(headingTag).append(" class=\"").append(cssClass).append("\"");
        if (!id.isEmpty()) {
            html.append(" id=\"").append(esc(id)).append("\"");
        }
        html.append(">").append(esc(title)).append("</").append(headingTag).append(">\n");

        // Content elements (paragraphs, figures, tables, formulas, lists)
        List<Map<String, Object>> content = (List<Map<String, Object>>) section.get("content");
        if (content != null) {
            for (Map<String, Object> item : content) {
                buildContentItem(html, item);
            }
        }

        // Sub-sections (recursive)
        List<Map<String, Object>> subSections = (List<Map<String, Object>>) section.get("subSections");
        if (subSections != null) {
            for (Map<String, Object> sub : subSections) {
                buildSection(html, sub, level + 1);
            }
        }
    }

    @SuppressWarnings("unchecked")
    private void buildContentItem(StringBuilder html, Map<String, Object> item) {
        String type = str(item.get("type"));

        switch (type) {
            case "paragraph":
                String paraId = str(item.get("id"));
                html.append("<p");
                if (!paraId.isEmpty()) html.append(" id=\"").append(esc(paraId)).append("\"");
                html.append(">").append(str(item.get("html"))).append("</p>\n");
                break;

            case "figure":
                buildFigure(html, item);
                break;

            case "table":
                buildTable(html, item);
                break;

            case "display-formula":
                buildDisplayFormula(html, item);
                break;

            case "list":
                buildList(html, item);
                break;

            case "blockquote":
                html.append("<blockquote>").append(str(item.get("html"))).append("</blockquote>\n");
                break;
        }
    }

    private void buildFigure(StringBuilder html, Map<String, Object> fig) {
        String id = str(fig.get("id"));
        String label = str(fig.get("label"));
        String captionHtml = str(fig.get("captionHtml"));
        String graphicHref = str(fig.get("graphicHref"));

        html.append("<div class=\"figure-wrap\"");
        if (!id.isEmpty()) html.append(" id=\"").append(esc(id)).append("\"");
        html.append(">\n");

        // Image: 处理路径 — 剥离子目录前缀, 只使用文件名
        if (!graphicHref.isEmpty()) {
            String resolvedSrc = resolveImagePath(graphicHref);
            html.append("<img src=\"").append(esc(resolvedSrc)).append("\" alt=\"").append(esc(label)).append("\">\n");
        } else {
            html.append("<div class=\"fig-missing\">[Figure: ").append(esc(label)).append(" — image file not found]</div>\n");
        }

        // Label and caption
        if (!label.isEmpty()) {
            html.append("<div class=\"fig-label\">").append(esc(label)).append("</div>\n");
        }
        if (!captionHtml.isEmpty()) {
            html.append("<div class=\"fig-caption\"><p>").append(captionHtml).append("</p></div>\n");
        }

        html.append("</div>\n"); // .figure-wrap
    }

    /**
     * 解析图片路径。JATS XML中的路径可能是 "RCM46777/fig-01.jpg",
     * 但实际解压后可能只有文件名 "fig1.jpg"。
     * 策略: 提取纯文件名, 去掉子目录前缀。
     */
    private String resolveImagePath(String href) {
        // 提取文件名 (去掉路径前缀)
        String filename = href.replace('\\', '/');
        int lastSlash = filename.lastIndexOf('/');
        if (lastSlash >= 0) {
            filename = filename.substring(lastSlash + 1);
        }
        return filename;
    }

    @SuppressWarnings("unchecked")
    private void buildTable(StringBuilder html, Map<String, Object> tableData) {
        String id = str(tableData.get("id"));
        String label = str(tableData.get("label"));
        String captionHtml = str(tableData.get("captionHtml"));
        String tableHtml = str(tableData.get("tableHtml"));

        html.append("<div class=\"table-wrap\"");
        if (!id.isEmpty()) html.append(" id=\"").append(esc(id)).append("\"");
        html.append(">\n");

        // Label
        if (!label.isEmpty()) {
            html.append("<div class=\"table-label\">").append(esc(label)).append("</div>\n");
        }

        // Caption
        if (!captionHtml.isEmpty()) {
            html.append("<div class=\"table-caption\"><p>").append(captionHtml).append("</p></div>\n");
        }

        // Table HTML (保留原始结构和内联样式)
        if (!tableHtml.isEmpty()) {
            html.append(tableHtml).append("\n");
        }

        // Footnotes
        List<String> footnotes = (List<String>) tableData.get("footnotes");
        if (footnotes != null && !footnotes.isEmpty()) {
            html.append("<div class=\"table-wrap-foot\">\n");
            for (String fn : footnotes) {
                html.append("<p>").append(fn).append("</p>\n");
            }
            html.append("</div>\n");
        }

        html.append("</div>\n"); // .table-wrap
    }

    private void buildDisplayFormula(StringBuilder html, Map<String, Object> formula) {
        String id = str(formula.get("id"));
        String label = str(formula.get("label"));
        String mathml = str(formula.get("mathml"));

        html.append("<div class=\"display-formula\"");
        if (!id.isEmpty()) html.append(" id=\"").append(esc(id)).append("\"");
        html.append(">\n");

        // MathML content (pass through)
        if (!mathml.isEmpty()) {
            html.append(mathml).append("\n");
        }

        // Formula number label (right-aligned)
        if (!label.isEmpty()) {
            html.append("<span class=\"formula-label\">").append(esc(label)).append("</span>\n");
        }

        html.append("</div>\n"); // .display-formula
    }

    @SuppressWarnings("unchecked")
    private void buildList(StringBuilder html, Map<String, Object> listData) {
        String listType = str(listData.get("listType"));
        List<String> items = (List<String>) listData.get("items");
        if (items == null || items.isEmpty()) return;

        boolean ordered = "order".equals(listType) || "ordered".equals(listType);
        String tag = ordered ? "ol" : "ul";

        html.append("<").append(tag).append(">\n");
        for (String item : items) {
            html.append("<li>").append(item).append("</li>\n");
        }
        html.append("</").append(tag).append(">\n");
    }

    // ════════════════════════════════════════════════════════════════
    //  Back Matter
    // ════════════════════════════════════════════════════════════════

    @SuppressWarnings("unchecked")
    private void buildBackMatter(StringBuilder html) {
        boolean hasBack = false;

        // Check if there's any back matter content
        if (article.containsKey("acknowledgments")
                || article.containsKey("authorContributions")
                || article.containsKey("dataAvailability")
                || article.containsKey("conflictsOfInterest")
                || article.containsKey("funding")
                || article.containsKey("supplementaryMaterial")
                || article.containsKey("glossaryContent")
                || article.containsKey("references")
                || article.containsKey("backFootnotes")) {
            hasBack = true;
        }

        if (!hasBack) return;

        html.append("<div class=\"article-back\">\n");

        // Acknowledgments
        buildBackSection(html, "acknowledgments", "Acknowledgments", "acknowledgment");

        // Author Contributions
        buildBackSection(html, "authorContributions", "Author Contributions", "author-contributions");

        // Data Availability
        buildBackSection(html, "dataAvailability", "Data Availability", "data-availability");

        // Funding
        buildFunding(html);

        // Conflicts of Interest
        buildBackSection(html, "conflictsOfInterest", "Conflicts of Interest", "conflicts");

        // Supplementary Material
        buildBackSection(html, "supplementaryMaterial", "Supplementary Material", "supplementary");

        // Glossary
        buildGlossary(html);

        // References
        buildReferences(html);

        // Back footnotes (Publisher's Note)
        buildBackFootnotes(html);

        html.append("</div>\n"); // .article-back
    }

    @SuppressWarnings("unchecked")
    private void buildBackSection(StringBuilder html, String key, String title, String cssClass) {
        List<String> items = (List<String>) article.get(key);
        if (items == null || items.isEmpty()) return;

        html.append("<div class=\"back-section ").append(cssClass).append("\">\n");
        html.append("<div class=\"back-title\">").append(esc(title)).append("</div>\n");
        for (String item : items) {
            html.append("<p>").append(item).append("</p>\n");
        }
        html.append("</div>\n");
    }

    @SuppressWarnings("unchecked")
    private void buildFunding(StringBuilder html) {
        List<String> items = (List<String>) article.get("funding");
        if (items == null || items.isEmpty()) return;

        html.append("<div class=\"back-section funding\">\n");
        html.append("<div class=\"back-title\">Funding</div>\n");
        for (String item : items) {
            html.append("<p>").append(esc(item)).append("</p>\n");
        }
        html.append("</div>\n");
    }

    @SuppressWarnings("unchecked")
    private void buildGlossary(StringBuilder html) {
        String title = str(article.get("glossaryTitle"));
        List<String> content = (List<String>) article.get("glossaryContent");
        if (content == null || content.isEmpty()) return;

        html.append("<div class=\"back-section glossary\">\n");
        if (!title.isEmpty()) {
            html.append("<div class=\"back-title\">").append(esc(title)).append("</div>\n");
        }
        for (String para : content) {
            html.append("<p>").append(para).append("</p>\n");
        }
        html.append("</div>\n");
    }

    @SuppressWarnings("unchecked")
    private void buildReferences(StringBuilder html) {
        List<Map<String, String>> references = (List<Map<String, String>>) article.get("references");
        if (references == null || references.isEmpty()) return;

        html.append("<div class=\"ref-list\">\n");
        html.append("<div class=\"back-title\">References</div>\n");

        for (int i = 0; i < references.size(); i++) {
            Map<String, String> ref = references.get(i);
            String refId = ref.get("id");
            String label = ref.get("label");
            String formatted = ref.get("formatted");
            String doi = ref.get("doi");

            html.append("<div class=\"ref-item\"");
            if (refId != null && !refId.isEmpty()) {
                html.append(" id=\"").append(esc(refId)).append("\"");
            }
            html.append(">\n");

            // Reference number
            String number = label != null ? label : "[" + (i + 1) + "]";
            html.append(esc(number)).append(" ");

            // Formatted citation text
            html.append(formatted);

            // DOI link
            if (doi != null && !doi.isEmpty()) {
                html.append(" <a href=\"").append(esc(doi)).append("\">").append(esc(doi)).append("</a>");
            }

            html.append("\n</div>\n");
        }

        html.append("</div>\n"); // .ref-list
    }

    @SuppressWarnings("unchecked")
    private void buildBackFootnotes(StringBuilder html) {
        List<String> footnotes = (List<String>) article.get("backFootnotes");
        if (footnotes == null || footnotes.isEmpty()) return;

        html.append("<div class=\"publisher-note\">\n");
        for (String fn : footnotes) {
            html.append("<p>").append(fn).append("</p>\n");
        }
        html.append("</div>\n");
    }

    // ════════════════════════════════════════════════════════════════
    //  Utility methods
    // ════════════════════════════════════════════════════════════════

    private String buildFullName(Map<String, Object> person) {
        String given = str(person.get("givenNames"));
        String surname = str(person.get("surname"));
        if (!given.isEmpty() && !surname.isEmpty()) {
            return given + " " + surname;
        } else if (!surname.isEmpty()) {
            return surname;
        } else {
            return given;
        }
    }

    private String getArticleTitle() {
        String title = str(article.get("articleTitle"));
        if (title.length() > 100) return title.substring(0, 97) + "...";
        return title;
    }

    private String getShortTitle() {
        String title = str(article.get("articleTitle"));
        if (title.length() > 60) return title.substring(0, 57) + "...";
        return title;
    }

    private String getJournalAbbrev() {
        String abbr = str(article.get("journalAbbrev"));
        if (!abbr.isEmpty()) return abbr;
        return str(article.get("journalTitle"));
    }

    private String str(Object obj) {
        return obj == null ? "" : obj.toString();
    }

    private String esc(String text) {
        if (text == null) return "";
        return text
                .replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;");
    }
}
