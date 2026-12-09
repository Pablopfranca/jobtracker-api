package com.jobtracker.service;

import java.util.List;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

@Component
public class ResumeTemplates {
    public record Template(String id, String name, String source) {}

    public record Layout(
            int margin,
            int nameSize,
            int headingSize,
            int bodySize,
            int gap,
            String color,
            boolean centered,
            boolean banner,
            boolean rules,
            boolean uppercase) {}

    static final Layout DEFAULT =
            new Layout(48, 20, 14, 11, 7, "222222", false, false, false, false);

    private static final List<Template> TEMPLATES =
            List.of(
                    new Template("azul", "Cabeçalho azul", "curriculo-wanderson-carvalho.pdf"),
                    new Template("classico", "Clássico", "curriculo-wanderson-carvalho (1).pdf"),
                    new Template(
                            "centralizado", "Centralizado", "curriculo-wanderson-carvalho (2).pdf"),
                    new Template("ats", "ATS", "Curriculo_Wanderson_Carvalho_ATS.pdf"));

    public List<Template> list() {
        return TEMPLATES.stream()
                .filter(t -> new ClassPathResource("resume-templates/" + t.source()).exists())
                .toList();
    }

    public Layout layout(String id) {
        if (list().stream().noneMatch(t -> t.id().equals(id)))
            throw new IllegalArgumentException("Modelo de currículo inválido.");
        return switch (id) {
            case "azul" -> new Layout(45, 23, 12, 10, 6, "211D62", false, true, true, true);
            case "classico" -> new Layout(56, 22, 12, 10, 5, "333333", false, false, false, true);
            case "centralizado" -> new Layout(45, 25, 11, 10, 6, "333333", true, false, true, true);
            case "ats" -> new Layout(58, 19, 11, 10, 4, "193654", false, false, true, true);
            default -> throw new IllegalArgumentException("Modelo de currículo inválido.");
        };
    }
}
