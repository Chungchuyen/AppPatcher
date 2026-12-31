package com.apppatcher.module.backup;

import org.w3c.dom.Document;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import javax.xml.parsers.DocumentBuilderFactory;

/**
 * Đọc/ghi XML shared_prefs của TikTok cho sao lưu/khôi phục (v1.4.8).
 *
 * <p>Parser XML của Android (ColorOS 17) không hỗ trợ feature
 * {@code http://apache.org/xml/features/disallow-doctype-decl}: gọi
 * {@code setFeature} với feature đó ném ParserConfigurationException ngay,
 * làm khôi phục v1.4.7 dừng ở giai đoạn phân tích file TikTok sau ghi.
 * Vì vậy chống XXE bằng cách Android hỗ trợ được: file shared_prefs thật
 * không bao giờ chứa DOCTYPE nên từ chối thẳng chuỗi DOCTYPE trước khi
 * parse, tắt mở rộng thực thể, và mọi feature tuỳ chọn đều bọc try/catch
 * riêng để feature nào không hỗ trợ thì bỏ qua thay vì vỡ cả lượt parse.
 */
public final class PrefsXml {
    private PrefsXml() {}

    /** Parse XML shared_prefs thành map có kiểu; giữ cả key lạ để ghi merge. */
    public static LinkedHashMap<String, Object> parse(String xml) throws Exception {
        if (xml.toUpperCase(Locale.ROOT).contains("<!DOCTYPE")) {
            throw new IllegalArgumentException(
                    "File cấu hình chứa DOCTYPE, không phải shared_prefs hợp lệ");
        }
        DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
        // Feature nào parser không hỗ trợ thì bỏ qua, không vỡ lượt parse.
        tryFeature(factory, "http://apache.org/xml/features/disallow-doctype-decl", true);
        tryFeature(factory, "http://xml.org/sax/features/external-general-entities", false);
        tryFeature(factory, "http://xml.org/sax/features/external-parameter-entities", false);
        tryFeature(factory, "http://apache.org/xml/features/nonvalidating/load-external-dtd", false);
        try {
            factory.setXIncludeAware(false);
        } catch (Throwable ignored) {
            // Parser không hỗ trợ thì thôi, DOCTYPE đã bị chặn ở trên.
        }
        try {
            factory.setExpandEntityReferences(false);
        } catch (Throwable ignored) {
            // Như trên.
        }
        Document doc = factory.newDocumentBuilder()
                .parse(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)));
        LinkedHashMap<String, Object> out = new LinkedHashMap<>();
        NodeList nodes = doc.getDocumentElement().getChildNodes();
        for (int i = 0; i < nodes.getLength(); i++) {
            Node node = nodes.item(i);
            if (node.getNodeType() != Node.ELEMENT_NODE) continue;
            Node nameNode = node.getAttributes() == null
                    ? null : node.getAttributes().getNamedItem("name");
            if (nameNode == null) continue;
            String name = nameNode.getNodeValue();
            Node valueNode = node.getAttributes().getNamedItem("value");
            String value = valueNode == null ? null : valueNode.getNodeValue();
            switch (node.getNodeName()) {
                case "boolean" -> out.put(name,
                        "true".equals(value) ? Boolean.TRUE
                                : "false".equals(value) ? Boolean.FALSE : null);
                case "string" -> out.put(name,
                        node.getTextContent() == null ? "" : node.getTextContent());
                case "int" -> out.put(name, parseIntOrNull(value));
                case "long" -> out.put(name, parseLongOrNull(value));
                case "float" -> out.put(name, parseFloatOrNull(value));
                case "set" -> {
                    List<String> items = new ArrayList<>();
                    NodeList children = node.getChildNodes();
                    for (int j = 0; j < children.getLength(); j++) {
                        Node child = children.item(j);
                        if ("string".equals(child.getNodeName())) {
                            items.add(child.getTextContent() == null
                                    ? "" : child.getTextContent());
                        }
                    }
                    out.put(name, items);
                }
                default -> out.put(name, null);
            }
        }
        return out;
    }

    private static void tryFeature(DocumentBuilderFactory factory,
                                   String feature, boolean value) {
        try {
            factory.setFeature(feature, value);
        } catch (Throwable ignored) {
            // Parser Android không hỗ trợ feature này; DOCTYPE đã chặn thẳng.
        }
    }

    private static Integer parseIntOrNull(String value) {
        try {
            return value == null ? null : Integer.valueOf(value);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static Long parseLongOrNull(String value) {
        try {
            return value == null ? null : Long.valueOf(value);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static Float parseFloatOrNull(String value) {
        try {
            return value == null ? null : Float.valueOf(value);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static String escapeXml(String s) {
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
                .replace("\"", "&quot;").replace("'", "&apos;");
    }

    /** Serialize map cấu hình thành XML shared_prefs Android đọc được. */
    public static String serialize(Map<String, ?> values) {
        StringBuilder out = new StringBuilder();
        out.append("<?xml version='1.0' encoding='utf-8' standalone='yes' ?>\n<map>\n");
        for (Map.Entry<String, ?> entry : values.entrySet()) {
            String name = escapeXml(entry.getKey());
            Object value = entry.getValue();
            if (value == null) {
                continue;
            } else if (value instanceof Boolean b) {
                out.append("    <boolean name=\"").append(name)
                        .append("\" value=\"").append(b).append("\" />\n");
            } else if (value instanceof String s) {
                out.append("    <string name=\"").append(name).append("\">")
                        .append(escapeXml(s)).append("</string>\n");
            } else if (value instanceof Integer n) {
                out.append("    <int name=\"").append(name)
                        .append("\" value=\"").append(n).append("\" />\n");
            } else if (value instanceof Long n) {
                out.append("    <long name=\"").append(name)
                        .append("\" value=\"").append(n).append("\" />\n");
            } else if (value instanceof Float n) {
                out.append("    <float name=\"").append(name)
                        .append("\" value=\"").append(n).append("\" />\n");
            } else if (value instanceof List<?> list) {
                out.append("    <set name=\"").append(name).append("\">\n");
                for (Object item : list) {
                    out.append("        <string>")
                            .append(escapeXml(String.valueOf(item)))
                            .append("</string>\n");
                }
                out.append("    </set>\n");
            } else {
                out.append("    <string name=\"").append(name).append("\">")
                        .append(escapeXml(String.valueOf(value))).append("</string>\n");
            }
        }
        out.append("</map>\n");
        return out.toString();
    }
}
