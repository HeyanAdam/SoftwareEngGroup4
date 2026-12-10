package com.group4.kaoyan.modules.questionfile.service;

import com.group4.kaoyan.common.BizException;
import lombok.extern.slf4j.Slf4j;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.apache.poi.xwpf.usermodel.XWPFParagraph;
import org.apache.poi.xwpf.usermodel.XWPFTable;
import org.apache.poi.xwpf.usermodel.XWPFTableCell;
import org.apache.poi.xwpf.usermodel.XWPFTableRow;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;

/**
 * 题目文档解析：把学生上传的 txt / md / docx / pdf 抽成纯文本。
 *
 * <p>只负责「文件 → 文本」，不做识别、不落库。文本上限 3500 字，
 * 因为聊天单条消息上限是 4000 字，留出提示语的位置。</p>
 */
@Slf4j
@Service
public class QuestionFileTextExtractor {

    /** 允许的扩展名（.doc 老格式不支持：POI 的 HWPF 不支持中文抽取，会出乱码） */
    private static final List<String> ALLOWED = List.of("txt", "md", "docx", "pdf");

    static final int MAX_CHARS = 3500;
    static final long MAX_BYTES = 10L * 1024 * 1024;
    private static final int MAX_PDF_PAGES = 10;

    /** 校验扩展名与大小，返回小写扩展名。 */
    public String validate(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new BizException("请选择要上传的文档");
        }
        if (file.getSize() > MAX_BYTES) {
            throw new BizException("文档最大 10MB，请压缩后再上传");
        }
        String name = file.getOriginalFilename() == null ? "" : file.getOriginalFilename();
        int dot = name.lastIndexOf('.');
        if (dot < 0 || dot == name.length() - 1) {
            throw new BizException("无法识别文件类型，请上传 txt / md / docx / pdf");
        }
        String ext = name.substring(dot + 1).toLowerCase(Locale.ROOT);
        if (!ALLOWED.contains(ext)) {
            throw new BizException("只支持 txt / md / docx / pdf，老版 .doc 请另存为 .docx");
        }
        return ext;
    }

    /** 抽取正文纯文本。抽不到文字（比如扫描版 PDF）时抛业务异常。 */
    public String extract(MultipartFile file, String ext) {
        String text = switch (ext) {
            case "txt", "md" -> readPlainText(file);
            case "docx" -> readDocx(file);
            case "pdf" -> readPdf(file);
            default -> throw new BizException("只支持 txt / md / docx / pdf");
        };
        String cleaned = text == null ? "" : text.replace("\r\n", "\n").replace('\r', '\n').trim();
        if (cleaned.isBlank()) {
            throw new BizException("没有从文档里读到文字，扫描版 PDF 请截图后用拍照搜题");
        }
        return cleaned;
    }

    /** 截断到上限，返回是否发生截断。 */
    public boolean truncated(String text) {
        return text != null && text.length() > MAX_CHARS;
    }

    public String clip(String text) {
        if (text == null) {
            return "";
        }
        return text.length() <= MAX_CHARS ? text : text.substring(0, MAX_CHARS);
    }

    /** txt / md：优先 UTF-8 严格解码，失败回退 GB18030（兼容 GBK 存的记事本）。 */
    private String readPlainText(MultipartFile file) {
        try {
            byte[] bytes = file.getBytes();
            String utf8 = strictDecode(bytes, StandardCharsets.UTF_8);
            if (utf8 != null) {
                return utf8;
            }
            String gb = strictDecode(bytes, Charset.forName("GB18030"));
            return gb == null ? new String(bytes, StandardCharsets.UTF_8) : gb;
        } catch (Exception e) {
            throw new BizException("读取文本文件失败：" + e.getMessage());
        }
    }

    private static String strictDecode(byte[] bytes, Charset charset) {
        try {
            return charset.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(bytes))
                    .toString();
        } catch (CharacterCodingException e) {
            return null;
        }
    }

    /** docx：段落 + 表格单元格，表格按行用 | 分隔，尽量保留题面结构。 */
    private String readDocx(MultipartFile file) {
        try (InputStream in = file.getInputStream(); XWPFDocument doc = new XWPFDocument(in)) {
            StringBuilder sb = new StringBuilder();
            for (XWPFParagraph p : doc.getParagraphs()) {
                String line = p.getText();
                if (line != null && !line.isBlank()) {
                    sb.append(line.trim()).append('\n');
                }
            }
            for (XWPFTable table : doc.getTables()) {
                for (XWPFTableRow row : table.getRows()) {
                    StringBuilder line = new StringBuilder();
                    for (XWPFTableCell cell : row.getTableCells()) {
                        if (line.length() > 0) {
                            line.append(" | ");
                        }
                        line.append(cell.getText() == null ? "" : cell.getText().trim());
                    }
                    if (!line.toString().isBlank()) {
                        sb.append(line).append('\n');
                    }
                }
            }
            return sb.toString();
        } catch (Exception e) {
            log.warn("docx 解析失败：{}", e.getMessage());
            throw new BizException("Word 文档解析失败，请确认是 .docx 而不是 .doc");
        }
    }

    /** pdf：只取前 10 页，避免大文件把内存撑爆。 */
    private String readPdf(MultipartFile file) {
        try (InputStream in = file.getInputStream(); PDDocument doc = PDDocument.load(in)) {
            PDFTextStripper stripper = new PDFTextStripper();
            stripper.setStartPage(1);
            stripper.setEndPage(Math.min(MAX_PDF_PAGES, Math.max(1, doc.getNumberOfPages())));
            return stripper.getText(doc);
        } catch (Exception e) {
            log.warn("pdf 解析失败：{}", e.getMessage());
            throw new BizException("PDF 解析失败，请换成截图后用拍照搜题");
        }
    }
}