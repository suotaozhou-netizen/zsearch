package com.zst.zsearch.biz.search.importer;

import org.apache.poi.openxml4j.exceptions.OpenXML4JException;
import org.apache.poi.openxml4j.opc.OPCPackage;
import org.apache.poi.openxml4j.util.ZipSecureFile;
import org.apache.poi.ss.usermodel.RichTextString;
import org.apache.poi.xssf.eventusermodel.ReadOnlySharedStringsTable;
import org.apache.poi.xssf.eventusermodel.XSSFReader;
import org.xml.sax.Attributes;
import org.xml.sax.InputSource;
import org.xml.sax.SAXException;
import org.xml.sax.XMLReader;
import org.xml.sax.helpers.DefaultHandler;

import javax.xml.XMLConstants;
import javax.xml.parsers.ParserConfigurationException;
import javax.xml.parsers.SAXParserFactory;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * 基于 SAX 的 xlsx 流式读取：逐行回调单元格文本，不构建整表对象，5 万行导入内存可控。
 */
final class XlsxSheetStreamer {

    private static final long MAX_ENTRY_SIZE = 512L * 1024 * 1024;

    static {
        // 部分导出工具生成的 styles.xml 压缩比低于 POI 默认 1% 阈值，会误报 zip bomb；
        // 调低阈值同时保留单条目解压上限，避免真正的压缩炸弹
        ZipSecureFile.setMinInflateRatio(0.001d);
        ZipSecureFile.setMaxEntrySize(MAX_ENTRY_SIZE);
    }

    interface RowConsumer {
        void accept(int rowNumber, List<String> cells);
    }

    private XlsxSheetStreamer() {
    }

    static void stream(Path file, RowConsumer consumer)
            throws IOException, SAXException, OpenXML4JException, ParserConfigurationException {
        try (OPCPackage pkg = OPCPackage.open(file.toFile())) {
            ReadOnlySharedStringsTable strings = new ReadOnlySharedStringsTable(pkg);
            XSSFReader.SheetIterator sheets = new XSSFReader(pkg).getSheetIterator();
            if (!sheets.hasNext()) {
                throw new IllegalArgumentException("Excel 中没有工作表");
            }
            SAXParserFactory factory = SAXParserFactory.newInstance();
            factory.setNamespaceAware(false);
            factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
            factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
            XMLReader reader = factory.newSAXParser().getXMLReader();
            reader.setContentHandler(new SheetHandler(strings, consumer));
            try (InputStream sheet = sheets.next()) {
                reader.parse(new InputSource(sheet));
            }
        }
    }

    private static final class SheetHandler extends DefaultHandler {

        private final ReadOnlySharedStringsTable strings;
        private final RowConsumer consumer;
        private final List<String> cells = new ArrayList<>();
        private final StringBuilder buffer = new StringBuilder();
        private final StringBuilder inline = new StringBuilder();
        private int currentRow;
        private int nextRow;
        private int currentCol;
        private int nextCol;
        private String cellType;
        private String rawValue;
        private boolean inValue;
        private boolean inInlineText;

        SheetHandler(ReadOnlySharedStringsTable strings, RowConsumer consumer) {
            this.strings = strings;
            this.consumer = consumer;
        }

        @Override
        public void startElement(String uri, String localName, String qName, Attributes attrs) {
            switch (qName) {
                case "row" -> {
                    String ref = attrs.getValue("r");
                    currentRow = ref != null ? parseInt(ref, nextRow + 1) : nextRow + 1;
                    nextRow = currentRow;
                    cells.clear();
                    nextCol = 0;
                }
                case "c" -> {
                    String ref = attrs.getValue("r");
                    currentCol = ref == null ? nextCol : columnIndex(ref);
                    nextCol = currentCol + 1;
                    cellType = attrs.getValue("t");
                    rawValue = null;
                    buffer.setLength(0);
                    inline.setLength(0);
                    inValue = false;
                    inInlineText = false;
                }
                case "v" -> inValue = true;
                case "t" -> inInlineText = true;
                default -> {
                }
            }
        }

        @Override
        public void characters(char[] ch, int start, int length) {
            if (inValue) {
                buffer.append(ch, start, length);
            } else if (inInlineText) {
                inline.append(ch, start, length);
            }
        }

        @Override
        public void endElement(String uri, String localName, String qName) {
            switch (qName) {
                case "v" -> {
                    rawValue = buffer.toString();
                    inValue = false;
                }
                case "t" -> inInlineText = false;
                case "c" -> addCell(currentCol, resolveCell());
                case "row" -> {
                    int size = cells.size();
                    while (size > 0 && cells.get(size - 1) == null) {
                        size--;
                    }
                    if (currentRow > 0) {
                        consumer.accept(currentRow, new ArrayList<>(cells.subList(0, size)));
                    }
                }
                default -> {
                }
            }
        }

        private String resolveCell() {
            if (cellType == null) {
                return rawValue == null ? "" : rawValue;
            }
            return switch (cellType) {
                case "s" -> sharedString(rawValue);
                case "inlineStr" -> inline.toString();
                case "b" -> "1".equals(rawValue) ? "true" : "false";
                case "e" -> "";
                default -> rawValue == null ? "" : rawValue;
            };
        }

        private String sharedString(String value) {
            int index = parseInt(value, -1);
            if (index < 0) {
                return "";
            }
            try {
                RichTextString text = strings.getItemAt(index);
                return text == null ? "" : text.getString();
            } catch (RuntimeException e) {
                return "";
            }
        }

        private void addCell(int col, String value) {
            while (cells.size() <= col) {
                cells.add(null);
            }
            cells.set(col, value.trim());
        }

        private static int parseInt(String value, int fallback) {
            try {
                return Integer.parseInt(value.trim());
            } catch (NumberFormatException e) {
                return fallback;
            }
        }

        private static int columnIndex(String ref) {
            int column = 0;
            for (int i = 0; i < ref.length(); i++) {
                char c = ref.charAt(i);
                if (c >= 'A' && c <= 'Z') {
                    column = column * 26 + (c - 'A' + 1);
                } else {
                    break;
                }
            }
            return Math.max(column - 1, 0);
        }
    }
}