package com.imrpress.xmltopdf;

import org.springframework.boot.CommandLineRunner;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * IMR Press JATS XML to PDF Typesetting Engine
 *
 * <p>命令行用法:</p>
 * <pre>
 *   java -jar xml-to-pdf.jar &lt;jats-xml-path&gt; [output-pdf-path] [figure-dir]
 *
 *   参数:
 *     jats-xml-path    JATS XML文件路径 (必需)
 *     output-pdf-path  输出PDF文件路径 (可选, 默认为同目录下同名.pdf)
 *     figure-dir       图片文件目录 (可选, 默认为JATS XML同目录)
 *
 *   示例:
 *     java -jar xml-to-pdf.jar sample.xml
 *     java -jar xml-to-pdf.jar sample.xml output.pdf
 *     java -jar xml-to-pdf.jar sample.xml output.pdf ./figures/
 * </pre>
 *
 * <p>技术栈:
 * <ul>
 *   <li>JATS XML解析: Java DOM + DTD绕过</li>
 *   <li>HTML生成: 程序化构建 (匹配调试HTML结构)</li>
 *   <li>CSS排版: CSS Paged Media (@page, columns, running elements)</li>
 *   <li>PDF渲染: OpenHTMLtoPDF + MathMLDrawer + BatikSVGDrawer</li>
 *   <li>字体: Times New Roman 内嵌 (Normal/Bold/Italic/Bold-Italic)</li>
 * </ul>
 *
 * @author IMR Press XML-to-PDF Engine
 */
@SpringBootApplication
public class JatsToPdfApplication implements CommandLineRunner {

    private static final String CSS_CLASSPATH = "/css/imr-journal.css";

    public static void main(String[] args) {
        SpringApplication.run(JatsToPdfApplication.class, args);
    }

    @Override
    public void run(String... args) throws Exception {
        // 解析命令行参数
        if (args.length < 1) {
            printUsage();
            return;
        }

        String jatsXmlPath = args[0];
        String outputPdfPath = args.length >= 2 ? args[1] : deriveOutputPath(jatsXmlPath);
        String figureDir = args.length >= 3 ? args[2] : new File(jatsXmlPath).getParent();

        // 验证输入文件
        File jatsFile = new File(jatsXmlPath);
        if (!jatsFile.exists()) {
            System.err.println("错误: JATS XML文件不存在: " + jatsXmlPath);
            System.exit(1);
        }

        System.out.println("═══════════════════════════════════════════");
        System.out.println("  IMR Press JATS XML → PDF 排版引擎");
        System.out.println("═══════════════════════════════════════════");
        System.out.println("输入文件: " + jatsXmlPath);
        System.out.println("输出文件: " + outputPdfPath);
        System.out.println("图片目录: " + figureDir);
        System.out.println("═══════════════════════════════════════════");

        try {
            // 加载CSS
            String cssContent = JatsToPdfConverter.loadCssFromClasspath(CSS_CLASSPATH);

            // 读取JATS XML
            String jatsXmlContent = JatsToPdfConverter.readFileUtf8(jatsXmlPath);

            // 检查是否需要dump中间HTML
            String dumpHtmlPath = System.getProperty("dump.html");

            // 创建转换器并执行转换
            JatsToPdfConverter converter = new JatsToPdfConverter(cssContent, figureDir);
            converter.convert(jatsXmlContent, outputPdfPath, figureDir);

            // 可选: dump中间HTML用于调试
            if (dumpHtmlPath != null && !dumpHtmlPath.isEmpty()) {
                java.nio.file.Files.writeString(java.nio.file.Path.of(dumpHtmlPath),
                    converter.getLastHtml());
                System.out.println("调试HTML已保存: " + dumpHtmlPath);
            }

            System.out.println("═══════════════════════════════════════════");
            System.out.println("  转换完成!");
            System.out.println("  输出: " + new File(outputPdfPath).getAbsolutePath());
            System.out.println("═══════════════════════════════════════════");

        } catch (Exception e) {
            System.err.println("转换失败: " + e.getMessage());
            e.printStackTrace();
            System.exit(1);
        }
    }

    /**
     * 从输入XML路径推导默认的PDF输出路径。
     */
    private String deriveOutputPath(String xmlPath) {
        String name = xmlPath;
        if (name.endsWith(".xml")) {
            name = name.substring(0, name.length() - 4);
        }
        return name + ".pdf";
    }

    private void printUsage() {
        System.out.println("IMR Press JATS XML to PDF Typesetting Engine");
        System.out.println();
        System.out.println("用法: java -jar xml-to-pdf.jar <jats-xml-path> [output-pdf-path] [figure-dir]");
        System.out.println();
        System.out.println("参数:");
        System.out.println("  jats-xml-path    JATS XML文件路径 (必需)");
        System.out.println("  output-pdf-path  输出PDF文件路径 (可选)");
        System.out.println("  figure-dir       图片文件目录 (可选)");
        System.out.println();
        System.out.println("示例:");
        System.out.println("  java -jar xml-to-pdf.jar 初始文件.xml");
        System.out.println("  java -jar xml-to-pdf.jar 初始文件.xml output.pdf");
        System.out.println("  java -jar xml-to-pdf.jar 初始文件.xml output.pdf ./figures/");
    }
}
