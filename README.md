# IMR Press JATS XML to PDF Typesetting Engine

## 项目概述

为 **IMR Press** 出版社（www.imrpress.com）量身定做的 JATS XML 到 PDF 学术期刊排版引擎。

支持 IMR Press 旗下期刊：
- **Reviews in Cardiovascular Medicine (RCM)** — _Rev. Cardiovasc. Med._
- **Journal of Integrative Neuroscience (JIN)** — _J. Integr. Neurosci._
- **The Heart Surgery Forum (HSF)**
- **Frontiers in Bioscience (FBL/FBS/FBE)**

## 技术栈

| 层次 | 技术 | 版本 |
|------|------|------|
| 语言 | Java | 21+ |
| 构建工具 | Maven | 3.9+ |
| 框架 | Spring Boot | 3.5.9 |
| PDF渲染 | **OpenHTMLtoPDF** + PDFBox | 1.0.10 |
| 数学公式 | **MathMLDrawer** (JEuclid内核) | 1.0.10 |
| SVG支持 | **BatikSVGDrawer** | 1.0.10 |
| HTML处理 | Jsoup | 1.18.1 |
| 字体 | Times New Roman (内嵌TTF) | — |

## 核心流水线

```
JATS XML → [JatsParser] → 结构化数据 → [HtmlBuilder] → HTML+CSS → [OpenHTMLtoPDF] → PDF
```

### 设计理念（继承自基线代码）

1. **Java编排 + CSS排版 + OpenHTMLtoPDF渲染** — 基线代码验证的最佳路径
2. **DTD绕过** — 自定义EntityResolver忽略所有DTD请求，无需网络访问
3. **MathML原样保留** — 由MathMLDrawer渲染为SVG后嵌入PDF
4. **CSS分页媒体** — `@page`规则、`column-count`双栏、`page-break-*`分页控制
5. **TTF字体内嵌** — 确保PDF在任何设备上显示一致

## 已实现功能

### 核心功能
- 标题、作者、摘要、关键词的正确渲染 ✓
- 结构化摘要（Background/Methods/Results/Conclusions）✓
- 非结构化摘要 ✓
- 正文段落与章节结构（最多4级嵌套）✓
- 双栏排版 `column-count: 2` ✓
- 图片自动编号与嵌入 ✓
- 表格（学术三线表，保留内联样式）✓
- 数学公式 MathML 渲染 ✓
- 参考文献 Vancouver 编号格式 ✓
- 页眉（期刊缩写）+ 页脚（页码）✓

### 技术实现
- DTD绕过的SAX/DOM解析器 ✓
- figure.zip 自动解压 ✓
- 图片路径智能解析 ✓
- element-citation + mixed-citation 双格式支持 ✓
- 表格内联样式保留 ✓
- 交叉引用超链接 ✓

## 项目结构

```
java版 XML_TO_PDF/
├── pom.xml                          # Maven 配置
├── mvnw                             # Maven Wrapper (Unix)
├── .mvn/wrapper/
│   ├── maven-wrapper.jar
│   └── maven-wrapper.properties
├── src/main/java/com/imrpress/xmltopdf/
│   ├── JatsToPdfApplication.java    # 主入口 (CLI)
│   ├── JatsToPdfConverter.java      # 核心转换器
│   ├── parser/
│   │   └── JatsParser.java         # JATS XML 解析器
│   └── builder/
│       └── HtmlBuilder.java         # HTML 构建器
├── src/main/resources/
│   ├── application.properties
│   ├── css/
│   │   └── imr-journal.css          # IMR Press 学术期刊 CSS
│   └── fonts/
│       ├── TimesNewRoman.ttf
│       ├── Arial.ttf
│       └── DroidSansFallback.ttf
```

## 使用方法

### 构建项目
```bash
./mvnw clean package -DskipTests
```

### 运行转换
```bash
java -jar target/xml-to-pdf-1.0.0.jar <jats-xml-path> [output-pdf-path] [figure-dir]
```

**参数说明：**
- `jats-xml-path` — JATS XML 文件路径（必需）
- `output-pdf-path` — 输出 PDF 文件路径（可选，默认同目录同名 .pdf）
- `figure-dir` — 图片文件目录（可选，默认为 XML 同目录，自动解压 figure.zip）

**示例：**
```bash
# 基本转换
java -jar target/xml-to-pdf-1.0.0.jar 初始文件.xml

# 指定输出路径
java -jar target/xml-to-pdf-1.0.0.jar 初始文件.xml output.pdf

# 指定图片目录
java -jar target/xml-to-pdf-1.0.0.jar 初始文件.xml output.pdf ./figures/
```

## 支持的 JATS 元素

### Front Matter
- `journal-meta` → 期刊引用行
- `article-title` → 文章标题
- `contrib-group/contrib` → 作者列表（含ORCID、通讯标记）
- `aff` → 所属机构
- `author-notes/corresp` → 通讯作者
- `abstract` → 摘要（支持结构化/非结构化）
- `kwd-group/kwd` → 关键词
- `history/date` → 投稿/修回/接收日期
- `permissions` → 版权声明

### Body
- `sec/title` → 章节标题（4级嵌套）
- `p` → 段落
- `bold`, `italic`, `sup`, `sub`, `sc`, `underline` → 内联格式
- `xref` → 交叉引用
- `ext-link` → 外部链接
- `fig` → 图片（含graphic引用）
- `table-wrap` → 表格（保留内联样式）
- `disp-formula` → 展示公式（MathML）
- `inline-formula` → 行内公式（MathML）
- `list` → 列表
- `blockquote` / `disp-quote` → 引用块

### Back Matter
- `ref-list/ref/element-citation` → 结构化参考文献
- `ref-list/ref/mixed-citation` → 文本化参考文献
- `ack` → 致谢
- `fn-group/fn` → 出版说明
- `glossary` → 缩略词表
- `supplementary-material` → 补充材料

## CSS 排版规范

基于 IMR Press 官方已发表论文 PDF 格式逆向分析：
- **纸张**：A4 (210×297mm)
- **页边距**：上下2cm, 左右1.8cm
- **正文字体**：Times New Roman 9pt
- **行高**：1.55
- **标题字号**：14pt bold
- **章节标题**：10pt bold
- **双栏间距**：5mm
- **参考文献**：8pt, 悬挂缩进
- **表格**：7.5pt, 三线表样式

## 已知限制 (OpenHTMLtoPDF 1.0.10)

- `column-span: all` 不支持 → 图片/表格在栏内显示
- `break-inside` 不支持 → 使用 `page-break-inside` 替代
- `string-set` 不支持 → 使用 `running elements` 替代
- MathML 渲染依赖 JEuclid → 复杂公式可能有渲染差异
