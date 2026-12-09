package com.jobtracker.service;

import com.jobtracker.dto.ResumeContent;
import java.io.*;
import java.net.URI;
import java.util.*;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.*;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.PDType0Font;
import org.apache.pdfbox.pdmodel.interactive.action.PDActionURI;
import org.apache.pdfbox.pdmodel.interactive.annotation.PDAnnotationLink;
import org.apache.pdfbox.pdmodel.interactive.annotation.PDBorderStyleDictionary;
import org.apache.pdfbox.text.PDFTextStripper;
import org.apache.poi.xwpf.extractor.XWPFWordExtractor;
import org.apache.poi.xwpf.usermodel.*;
import org.springframework.stereotype.Component;

/** One layout plan drives both files, including automatic and requested page breaks. */
@Component
public class ResumeRenderer {
    public record Files(byte[] pdf, byte[] docx) {}

    private record Line(String text, int size, String link, boolean newPage) {}

    public Files render(ResumeContent content) {
        return render(content, ResumeTemplates.DEFAULT);
    }

    public Files render(ResumeContent content, ResumeTemplates.Layout layout) {
        try (var pdf = new PDDocument();
                var fontStream =
                        PDDocument.class.getResourceAsStream(
                                "/org/apache/pdfbox/resources/ttf/LiberationSans-Regular.ttf")) {
            var font = PDType0Font.load(pdf, Objects.requireNonNull(fontStream));
            List<Line> lines = new ArrayList<>();
            add(lines, font, content.name(), layout.nameSize(), null, false, layout);
            add(
                    lines,
                    font,
                    content.email(),
                    layout.bodySize(),
                    URI.create("mailto:" + content.email()).toASCIIString(),
                    false,
                    layout);
            if (!content.phone().isBlank())
                add(lines, font, content.phone(), layout.bodySize(), null, false, layout);
            if (!content.location().isBlank())
                add(lines, font, content.location(), layout.bodySize(), null, false, layout);
            for (String link : content.links()) {
                URI uri = URI.create(link);
                if (!("https".equalsIgnoreCase(uri.getScheme())
                                || "http".equalsIgnoreCase(uri.getScheme()))
                        || uri.getHost() == null)
                    throw new IllegalArgumentException(
                            "Informe links completos com http:// ou https://.");
                add(lines, font, link, layout.bodySize(), uri.toASCIIString(), false, layout);
            }
            Set<String> titles = new HashSet<>();
            for (var section : sections(content)) {
                if (!titles.add(section.title()))
                    throw new IllegalArgumentException("Seção duplicada.");
                if (section.content().isBlank()) continue;
                add(
                        lines,
                        font,
                        layout.uppercase()
                                ? section.title().toUpperCase(Locale.ROOT)
                                : section.title(),
                        layout.headingSize(),
                        null,
                        section.pageBreakBefore(),
                        layout);
                add(lines, font, section.content(), layout.bodySize(), null, false, layout);
            }
            // Reserve room below a heading; use the same page boundaries in DOCX.
            float pageHeight =
                    layout == ResumeTemplates.DEFAULT
                            ? 738
                            : PDRectangle.A4.getHeight() - 2 * layout.margin() - 8;
            float remaining = pageHeight;
            List<Line> paginated = new ArrayList<>();
            for (var line : lines) {
                float height = line.size() + layout.gap() + headingSpace(line, layout);
                boolean nextPage =
                        !paginated.isEmpty()
                                && (line.newPage()
                                        || remaining
                                                < height
                                                        + (line.size() == layout.headingSize()
                                                                ? 36
                                                                : 0));
                if (nextPage) remaining = pageHeight;
                paginated.add(new Line(line.text(), line.size(), line.link(), nextPage));
                remaining -= height;
            }
            byte[] pdfBytes = pdf(pdf, font, paginated, layout);
            byte[] docxBytes = docx(paginated, layout);
            String expected =
                    normalize(paginated.stream().map(Line::text).reduce("", (a, b) -> a + " " + b));
            try (var reopened = Loader.loadPDF(pdfBytes);
                    var word = new XWPFDocument(new ByteArrayInputStream(docxBytes));
                    var extractor = new XWPFWordExtractor(word)) {
                if (!expected.equals(normalize(new PDFTextStripper().getText(reopened)))
                        || !expected.equals(normalize(extractor.getText())))
                    throw new IllegalStateException(
                            "A extração de texto não corresponde ao currículo. Revise os caracteres informados.");
            }
            return new Files(pdfBytes, docxBytes);
        } catch (IOException e) {
            throw new IllegalStateException(
                    "Não foi possível gerar os documentos do currículo.", e);
        }
    }

    private static String normalize(String text) {
        return text.replaceAll("\\s+", "").strip();
    }

    private static int inset(ResumeTemplates.Layout layout) {
        return layout == ResumeTemplates.DEFAULT ? 0 : 12;
    }

    private static int headingSpace(Line line, ResumeTemplates.Layout layout) {
        return layout != ResumeTemplates.DEFAULT && line.size() == layout.headingSize() ? 8 : 0;
    }

    private static float contentWidth(ResumeTemplates.Layout layout) {
        return layout == ResumeTemplates.DEFAULT
                ? 499
                : PDRectangle.A4.getWidth() - 2 * (layout.margin() + inset(layout));
    }

    private List<ResumeContent.Section> sections(ResumeContent content) {
        var sections = new ArrayList<>(content.sections());
        var entries = new ArrayList<String>();
        var dateFormat = java.time.format.DateTimeFormatter.ofPattern("dd/MM/yyyy");
        for (var experience : content.experiences()) {
            if (!experience.isPeriodValid())
                throw new IllegalArgumentException(
                        "Informe um período válido para cada experiência.");
            entries.add(
                    experience.role()
                            + " — "
                            + experience.company()
                            + "\n"
                            + experience.startDate().format(dateFormat)
                            + " a "
                            + (experience.current()
                                    ? "Atual"
                                    : experience.endDate().format(dateFormat))
                            + (experience.description().isBlank()
                                    ? ""
                                    : "\n" + experience.description()));
        }
        mergeSection(sections, "Experiência profissional", entries);
        entries = new ArrayList<>();
        for (var education : content.educations()) {
            if (!education.isPeriodValid())
                throw new IllegalArgumentException("Informe um período válido para cada formação.");
            entries.add(
                    education.course()
                            + " — "
                            + education.institution()
                            + "\n"
                            + education.level()
                            + ", "
                            + education.status()
                            + "\n"
                            + education.startDate().format(dateFormat)
                            + " a "
                            + (education.endDate() == null
                                    ? "Em andamento"
                                    : education.endDate().format(dateFormat)));
        }
        mergeSection(sections, "Formação", entries);
        entries = new ArrayList<>();
        for (var skill : content.skills()) {
            entries.add(
                    skill.name()
                            + (skill.category().isBlank() ? "" : " — " + skill.category())
                            + (skill.level().isBlank() ? "" : ", " + skill.level()));
        }
        mergeSection(sections, "Habilidades", entries);
        entries = new ArrayList<>();
        for (var language : content.languages()) {
            entries.add(language.name() + " — " + language.proficiency());
        }
        mergeSection(sections, "Idiomas", entries);
        entries = new ArrayList<>();
        for (var project : content.projects()) {
            if (!project.isUrlValid())
                throw new IllegalArgumentException(
                        "Informe um link válido para o projeto ou certificação.");
            entries.add(
                    project.type()
                            + ": "
                            + project.name()
                            + (project.organization().isBlank()
                                    ? ""
                                    : "\n" + project.organization())
                            + (project.date() == null
                                    ? ""
                                    : "\n"
                                            + (project.type().equals("Projeto")
                                                    ? "Conclusão: "
                                                    : "Emissão: ")
                                            + project.date().format(dateFormat))
                            + (project.description().isBlank() ? "" : "\n" + project.description())
                            + (project.url().isBlank() ? "" : "\n" + project.url()));
        }
        mergeSection(sections, "Projetos e certificações", entries);
        return sections;
    }

    private void mergeSection(
            List<ResumeContent.Section> sections, String title, List<String> entries) {
        if (entries.isEmpty()) return;
        int index = -1;
        for (int i = 0; i < sections.size(); i++) {
            if (sections.get(i).title().equals(title)) {
                index = i;
                break;
            }
        }
        var legacy =
                index < 0 ? new ResumeContent.Section(title, "", false) : sections.remove(index);
        if (!legacy.content().isBlank()) entries.addFirst(legacy.content());
        if (index < 0) {
            var order =
                    List.of(
                            "Resumo",
                            "Experiência profissional",
                            "Formação",
                            "Habilidades",
                            "Idiomas",
                            "Projetos e certificações");
            index = 0;
            while (index < sections.size()
                    && order.indexOf(sections.get(index).title()) < order.indexOf(title)) index++;
        }
        sections.add(
                index,
                new ResumeContent.Section(
                        title, String.join("\n\n", entries), legacy.pageBreakBefore()));
    }

    private void add(
            List<Line> lines,
            PDType0Font font,
            String text,
            int size,
            String link,
            boolean pageBreak,
            ResumeTemplates.Layout layout)
            throws IOException {
        text = text.replace("\r\n", "\n").replace('\r', '\n').replace('\t', ' ');
        for (int cp : text.codePoints().toArray()) {
            if (Character.isISOControl(cp) && cp != '\n')
                throw new IllegalArgumentException("Remova caracteres de controle do currículo.");
        }
        for (String paragraph : text.split("\n", -1)) {
            String paragraphLink = link == null ? httpLink(paragraph) : link;
            StringBuilder current = new StringBuilder();
            for (String word : paragraph.split("(?<= )", -1)) {
                // Code points also handle a long URL or word without clipping.
                if (current.length() > 0
                        && width(font, current + word, size) > contentWidth(layout)) {
                    lines.add(new Line(current.toString(), size, paragraphLink, pageBreak));
                    pageBreak = false;
                    current.setLength(0);
                }
                for (int cp : word.codePoints().toArray()) {
                    String character = new String(Character.toChars(cp));
                    float nextWidth;
                    try {
                        nextWidth = width(font, current + character, size);
                    } catch (IllegalArgumentException e) {
                        throw new IllegalArgumentException(
                                "O modelo não suporta o caractere: " + character);
                    }
                    if (nextWidth > contentWidth(layout) && current.length() > 0) {
                        lines.add(new Line(current.toString(), size, paragraphLink, pageBreak));
                        pageBreak = false;
                        current.setLength(0);
                    }
                    current.append(character);
                }
            }
            lines.add(new Line(current.toString(), size, paragraphLink, pageBreak));
            pageBreak = false;
        }
    }

    private float width(PDType0Font font, String text, int size) throws IOException {
        return font.getStringWidth(text) / 1000 * size;
    }

    private String httpLink(String text) {
        try {
            var uri = URI.create(text);
            return ("https".equalsIgnoreCase(uri.getScheme())
                                    || "http".equalsIgnoreCase(uri.getScheme()))
                            && uri.getHost() != null
                    ? uri.toASCIIString()
                    : null;
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    private byte[] pdf(
            PDDocument document, PDType0Font font, List<Line> lines, ResumeTemplates.Layout layout)
            throws IOException {
        PDPage page = null;
        PDPageContentStream stream = null;
        float y = 0;
        boolean header = true;
        var accent = java.awt.Color.decode("#" + layout.color());
        int lineIndex = 0;
        try {
            for (Line line : lines) {
                if (page == null || line.newPage()) {
                    if (stream != null) stream.close();
                    page = new PDPage(PDRectangle.A4);
                    document.addPage(page);
                    stream = new PDPageContentStream(document, page);
                    y =
                            layout == ResumeTemplates.DEFAULT
                                    ? 788
                                    : PDRectangle.A4.getHeight() - layout.margin() - 6;
                    if (header && layout.banner()) {
                        int height = 0;
                        for (int i = lineIndex; i < lines.size(); i++) {
                            var next = lines.get(i);
                            if (next.size() == layout.headingSize()
                                    || (i > lineIndex && next.newPage())) break;
                            height += next.size() + layout.gap();
                        }
                        if (height > 0) {
                            stream.setNonStrokingColor(accent);
                            stream.addRect(
                                    layout.margin(),
                                    y - height + 8,
                                    PDRectangle.A4.getWidth() - 2 * layout.margin(),
                                    height + line.size());
                            stream.fill();
                        }
                    }
                }
                boolean heading = line.size() == layout.headingSize();
                if (heading) header = false;
                y -= headingSpace(line, layout);
                float x = layout.margin() + inset(layout);
                if (header && layout.centered())
                    x = (PDRectangle.A4.getWidth() - width(font, line.text(), line.size())) / 2;
                stream.setNonStrokingColor(
                        header && layout.banner()
                                ? java.awt.Color.WHITE
                                : heading || line.size() == layout.nameSize()
                                        ? accent
                                        : java.awt.Color.DARK_GRAY);
                stream.beginText();
                stream.setFont(font, line.size());
                stream.newLineAtOffset(x, y);
                stream.showText(line.text());
                stream.endText();
                if (heading && layout.rules()) {
                    stream.setStrokingColor(accent);
                    stream.setLineWidth(0.4f);
                    stream.moveTo(x, y - 3);
                    stream.lineTo(PDRectangle.A4.getWidth() - layout.margin() - 12, y - 3);
                    stream.stroke();
                }
                if (line.link() != null && !line.text().isBlank()) {
                    var annotation = new PDAnnotationLink();
                    var border = new PDBorderStyleDictionary();
                    border.setWidth(0);
                    annotation.setBorderStyle(border);
                    annotation.setRectangle(
                            new PDRectangle(
                                    x,
                                    y - 3,
                                    width(font, line.text(), line.size()),
                                    line.size() + 5));
                    var action = new PDActionURI();
                    action.setURI(line.link());
                    annotation.setAction(action);
                    page.getAnnotations().add(annotation);
                }
                y -= line.size() + layout.gap();
                lineIndex++;
            }
        } finally {
            if (stream != null) stream.close();
        }
        var output = new ByteArrayOutputStream();
        document.save(output);
        return output.toByteArray();
    }

    private byte[] docx(List<Line> lines, ResumeTemplates.Layout layout) throws IOException {
        try (var document = new XWPFDocument();
                var output = new ByteArrayOutputStream()) {
            var section = document.getDocument().getBody().addNewSectPr();
            var size = section.addNewPgSz();
            size.setW(java.math.BigInteger.valueOf(11906));
            size.setH(java.math.BigInteger.valueOf(16838));
            var margins = section.addNewPgMar();
            margins.setLeft(java.math.BigInteger.valueOf((layout.margin() + inset(layout)) * 20L));
            margins.setRight(java.math.BigInteger.valueOf((layout.margin() + inset(layout)) * 20L));
            margins.setTop(java.math.BigInteger.valueOf(layout.margin() * 20L));
            margins.setBottom(java.math.BigInteger.valueOf(layout.margin() * 20L));
            boolean header = true;
            for (Line line : lines) {
                var paragraph = document.createParagraph();
                boolean heading = line.size() == layout.headingSize();
                if (heading) header = false;
                if (header && layout.centered()) paragraph.setAlignment(ParagraphAlignment.CENTER);
                if (header && layout.banner()) {
                    paragraph.getCTP().addNewPPr().addNewShd().setFill(layout.color());
                }
                if (heading && layout.rules()) {
                    paragraph.setBorderBottom(Borders.SINGLE);
                    paragraph.getCTP().getPPr().getPBdr().getBottom().setColor(layout.color());
                }
                paragraph.setPageBreak(line.newPage());
                paragraph.setSpacingBefore(headingSpace(line, layout) * 20);
                paragraph.setSpacingAfter(0);
                paragraph.setSpacingBetween(line.size() + layout.gap(), LineSpacingRule.EXACT);
                var run =
                        line.link() == null
                                ? paragraph.createRun()
                                : paragraph.createHyperlinkRun(line.link());
                run.setFontFamily("Liberation Sans");
                run.setFontSize(line.size());
                run.setColor(
                        header && layout.banner()
                                ? "FFFFFF"
                                : heading || line.size() == layout.nameSize()
                                        ? layout.color()
                                        : "333333");
                run.setText(line.text());
            }
            document.write(output);
            return output.toByteArray();
        }
    }
}
