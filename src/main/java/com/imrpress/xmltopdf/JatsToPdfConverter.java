package com.imrpress.xmltopdf;

import com.imrpress.xmltopdf.builder.HtmlBuilder;
import com.imrpress.xmltopdf.parser.JatsParser;
import com.openhtmltopdf.mathmlsupport.MathMLDrawer;
import com.openhtmltopdf.outputdevice.helper.BaseRendererBuilder.FontStyle;
import com.openhtmltopdf.pdfboxout.PdfRendererBuilder;
import com.openhtmltopdf.svgsupport.BatikSVGDrawer;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.EnumSet;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * JATS XML → PDF 核心转换器。
 *
 * <p>流水线: JATS XML → JatsParser → HtmlBuilder → Jsoup(CSS注入) → OpenHTMLtoPDF → PDF</p>
 *
 * <p>继承基线代码的核心精神:
 * <ul>
 *   <li>OpenHTMLtoPDF + MathMLDrawer 渲染数学公式</li>
 *   <li>BatikSVGDrawer 渲染SVG矢量图</li>
 *   <li>Jsoup规范化HTML并注入CSS</li>
 *   <li>TTF字体内嵌注册</li>
 *   <li>高性能模式 (useFastMode)</li>
 * </ul>
 *
 * @author IMR Press XML-to-PDF Engine
 */
public class JatsToPdfConverter {

    private final JatsParser parser;
    private final String cssContent;
    private final String figureBaseDir;  // 图片文件查找目录
    private String lastHtml;             // 保留最后一次生成的HTML (调试用)

    // 字体配置 (classpath资源路径)
    // 可用字体: TimesNewRoman.ttf (Normal), Arial.ttf (Bold/Headers),
    //           DroidSansFallback.ttf (CJK中文/日文/韩文回退)
    // {classpath, family, weight(400=normal,700=bold), style(NORMAL/ITALIC)}
    private static final Object[][] FONT_CONFIG = {
            {"/fonts/TimesNewRoman.ttf", "Times New Roman", 400, FontStyle.NORMAL},
            {"/fonts/Arial.ttf", "Times New Roman", 700, FontStyle.NORMAL},
            {"/fonts/Arial.ttf", "Times New Roman", 400, FontStyle.ITALIC},
            {"/fonts/Arial.ttf", "Times New Roman", 700, FontStyle.ITALIC},
            {"/fonts/DroidSansFallback.ttf", "DroidSansFallback", 400, FontStyle.NORMAL},
            {"/fonts/DroidSansFallback.ttf", "DroidSansFallback", 700, FontStyle.NORMAL},
    };

    /**
     * 创建转换器实例。
     *
     * @param cssContent   CSS样式表内容
     * @param figureBaseDir 图片文件根目录 (可为null, 则从JATS XML同目录查找)
     */
    public JatsToPdfConverter(String cssContent, String figureBaseDir) throws Exception {
        this.parser = new JatsParser();
        this.cssContent = cssContent;
        this.figureBaseDir = figureBaseDir;
    }

    /**
     * 执行JATS XML到PDF的完整转换。
     *
     * @param jatsXmlContent JATS XML字符串
     * @param outputPdfPath  输出PDF文件路径
     * @param jatsSourceDir  JATS XML所在目录 (用于解析图片相对路径)
     */
    public void convert(String jatsXmlContent, String outputPdfPath, String jatsSourceDir) throws Exception {
        // Step 0: 准备图片目录 (自动解压figure.zip)
        Path figureDir = prepareFigureDirectory(jatsSourceDir);

        // Step 1: Parse JATS XML
        System.out.println("[1/4] 解析JATS XML...");
        Map<String, Object> article = parser.parse(jatsXmlContent);

        // Step 2: Build HTML
        System.out.println("[2/4] 构建HTML文档...");
        HtmlBuilder htmlBuilder = new HtmlBuilder(article, cssContent);
        String htmlContent = htmlBuilder.build();

        // Step 3: Inject CSS and normalize HTML via Jsoup
        System.out.println("[3/4] 注入CSS并规范化HTML...");
        String finalHtml = normalizeHtml(htmlContent);
        this.lastHtml = finalHtml;

        // Step 4: Render PDF via OpenHTMLtoPDF
        System.out.println("[4/4] 渲染PDF...");
        renderPdf(finalHtml, outputPdfPath, figureDir.toString());

        System.out.println("PDF生成成功: " + outputPdfPath);
    }

    /**
     * 准备图片目录。如果存在figure.zip则自动解压到临时目录。
     */
    private Path prepareFigureDirectory(String sourceDir) throws IOException {
        Path srcDir = Path.of(sourceDir);

        // Check for figure.zip / figures.zip
        Path figureZip = srcDir.resolve("figure.zip");
        if (!Files.exists(figureZip)) {
            figureZip = srcDir.resolve("figures.zip");
        }

        if (Files.exists(figureZip)) {
            // Extract to temp directory
            Path extractDir = srcDir.resolve("_figures_extracted");
            if (!Files.exists(extractDir)) {
                Files.createDirectories(extractDir);
                System.out.println("[0/4] 解压图片文件: " + figureZip.getFileName());
                try (ZipInputStream zis = new ZipInputStream(Files.newInputStream(figureZip))) {
                    ZipEntry entry;
                    while ((entry = zis.getNextEntry()) != null) {
                        if (!entry.isDirectory()) {
                            Path outPath = extractDir.resolve(entry.getName());
                            Files.createDirectories(outPath.getParent());
                            Files.copy(zis, outPath, StandardCopyOption.REPLACE_EXISTING);
                        }
                        zis.closeEntry();
                    }
                }
            }
            return extractDir;
        }

        return srcDir;
    }

    /**
     * 使用Jsoup规范化HTML：注入CSS、设置XML输出模式、确保MathML兼容。
     *
     * <p>关键: XML输出模式确保MathML标签不被Jsoup破坏,
     * XHTML转义模式确保特殊字符正确编码。</p>
     */
    private String normalizeHtml(String htmlContent) {
        Document doc = Jsoup.parse(htmlContent, "UTF-8");

        // 确保有meta charset
        if (doc.head().select("meta[charset]").isEmpty()) {
            doc.head().appendElement("meta").attr("charset", "UTF-8");
        }

        // 强制Jsoup输出严格的XML格式 (关键: 防止MathML被破坏)
        doc.outputSettings().syntax(Document.OutputSettings.Syntax.xml);
        doc.outputSettings().escapeMode(org.jsoup.nodes.Entities.EscapeMode.xhtml);

        return doc.html();
    }

    /**
     * 使用OpenHTMLtoPDF渲染HTML为PDF。
     *
     * <p>核心配置:
     * <ul>
     *   <li>MathMLDrawer — JEuclid内核 MathML → SVG 渲染</li>
     *   <li>BatikSVGDrawer — SVG矢量图支持</li>
     *   <li>useFastMode — 高性能渲染模式</li>
     *   <li>TTF字体注册 — Times New Roman (normal/bold/italic/bold-italic)</li>
     * </ul>
     */
    private void renderPdf(String htmlContent, String outputPdfPath, String baseDir) throws Exception {
        File outputFile = new File(outputPdfPath);

        try (FileOutputStream fos = new FileOutputStream(outputFile)) {
            PdfRendererBuilder builder = new PdfRendererBuilder();

            builder.useFastMode();

            // 注册字体
            for (Object[] fontCfg : FONT_CONFIG) {
                final String classpath = (String) fontCfg[0];
                final String family = (String) fontCfg[1];
                final Integer weight = (Integer) fontCfg[2];
                final FontStyle style = (FontStyle) fontCfg[3];
                builder.useFont(
                        () -> JatsToPdfConverter.class.getResourceAsStream(classpath),
                        family, weight, style, true);
            }

            // SVG支持 (公式渲染依赖)
            builder.useSVGDrawer(new BatikSVGDrawer());

            // MathML支持 (核心: JATS XML中的数学公式)
            builder.useMathMLDrawer(new MathMLDrawer());

            // 设置基础URI (用于解析相对路径的图片)
            String baseUri = baseDir != null
                    ? new File(baseDir).toURI().toString()
                    : new File(".").toURI().toString();

            builder.withHtmlContent(htmlContent, baseUri);

            builder.toStream(fos);
            builder.run();
        }
    }

    // ════════════════════════════════════════════════════════════════
    //  静态工具方法
    // ════════════════════════════════════════════════════════════════

    /**
     * 从classpath加载CSS内容。
     */
    public static String loadCssFromClasspath(String classpath) throws IOException {
        InputStream is = JatsToPdfConverter.class.getResourceAsStream(classpath);
        if (is == null) {
            throw new FileNotFoundException("CSS资源未找到: " + classpath);
        }
        return new String(is.readAllBytes(), StandardCharsets.UTF_8);
    }

    /**
     * 获取最后一次转换生成的HTML (调试用)。
     */
    public String getLastHtml() {
        return lastHtml;
    }

    /**
     * 从文件系统读取文件内容 (UTF-8)。
     */
    public static String readFileUtf8(String filePath) throws IOException {
        return Files.readString(Path.of(filePath), StandardCharsets.UTF_8);
    }
}
