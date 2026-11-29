package com.group4.kaoyan.modules.knowledge.parse;

import com.group4.kaoyan.common.BizException;
import com.group4.kaoyan.common.ErrorCode;
import lombok.extern.slf4j.Slf4j;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.apache.poi.xwpf.usermodel.XWPFParagraph;
import org.apache.poi.xwpf.usermodel.XWPFTable;
import org.apache.poi.xwpf.usermodel.XWPFTableCell;
import org.apache.poi.xwpf.usermodel.XWPFTableRow;
import org.springframework.stereotype.Component;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * 按扩展名解析文档为纯文本。扫描版 PDF 需要 OCR，此处不处理。
 *
 * <p>数一知识库需要页码元数据，所以额外提供 {@link #parsePages}：
 * PDF 逐页解析并带上真实页码，其它格式按单页返回（pageNo 为 null）。</p>
 */
@Slf4j
@Component
public class DocumentParserFactory {

    /** 解析结果的一页；{@code pageNo} 从 1 开始，非分页文档为 null。 */
    public record PageText(Integer pageNo, String text) {
    }

    public String parse(InputStream in, String ext) {
        StringBuilder sb = new StringBuilder();
        for (PageText page : parsePages(in, ext)) {
            sb.append(page.text()).append('\n');
        }
        return sb.toString();
    }

    public List<PageText> parsePages(InputStream in, String ext) {
        String e = ext == null ? "" : ext.toLowerCase().replace(".", "");
        try {
            return switch (e) {
                case "pdf" -> parsePdfPages(in);
                case "docx" -> List.of(new PageText(null, parseDocx(in)));
                case "txt", "md", "markdown", "csv" ->
                        List.of(new PageText(null, new String(in.readAllBytes(), StandardCharsets.UTF_8)));
                default -> throw new BizException("暂不支持的文件类型：" + ext);
            };
        } catch (BizException e2) {
            throw e2;
        } catch (Exception ex) {
            throw new BizException(ErrorCode.SERVER_ERROR,
                    "文档解析失败：" + ex.getMessage());
        }
    }

    private List<PageText> parsePdfPages(InputStream in) throws Exception {
        try (PDDocument doc = PDDocument.load(in)) {
            int pages = doc.getNumberOfPages();
            List<PageText> result = new ArrayList<>(pages);
            for (int i = 1; i <= pages; i++) {
                PDFTextStripper stripper = new PDFTextStripper();
                stripper.setSortByPosition(true);
                stripper.setStartPage(i);
                stripper.setEndPage(i);
                String text = stripper.getText(doc);
                if (text != null && !text.isBlank()) {
                    result.add(new PageText(i, text));
                }
            }
            return result;
        }
    }

    private String parseDocx(InputStream in) throws Exception {
        StringBuilder sb = new StringBuilder();
        try (XWPFDocument doc = new XWPFDocument(in)) {
            for (XWPFParagraph p : doc.getParagraphs()) {
                if (!p.getText().isBlank()) {
                    sb.append(p.getText()).append('\n');
                }
            }
            for (XWPFTable table : doc.getTables()) {
                for (XWPFTableRow row : table.getRows()) {
                    for (XWPFTableCell cell : row.getTableCells()) {
                        sb.append(cell.getText()).append('\t');
                    }
                    sb.append('\n');
                }
            }
        }
        return sb.toString();
    }
}
