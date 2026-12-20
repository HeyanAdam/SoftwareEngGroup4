package com.group4.kaoyan.platform.security.upload;

import com.group4.kaoyan.common.BizException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 压缩包内部检查的单测（宏 / zip slip / 压缩炸弹）。 */
class ArchiveInspectorTest {

    /** 造一个 zip：entries 为「条目名 → 内容」。 */
    private static byte[] zip(String... nameAndContent) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (ZipOutputStream zos = new ZipOutputStream(out)) {
            for (int i = 0; i < nameAndContent.length; i += 2) {
                zos.putNextEntry(new ZipEntry(nameAndContent[i]));
                if (i + 1 < nameAndContent.length && nameAndContent[i + 1] != null) {
                    zos.write(nameAndContent[i + 1].getBytes(StandardCharsets.UTF_8));
                }
                zos.closeEntry();
            }
        }
        return out.toByteArray();
    }

    @Test
    @DisplayName("正常压缩包放行")
    void acceptsNormalZip() throws IOException {
        byte[] data = zip("docs/readme.txt", "hello", "课程/大纲.md", "# 大纲");
        assertDoesNotThrow(() -> ArchiveInspector.requireSafeArchive(
                new ByteArrayInputStream(data), "资料.zip"));
    }

    @Test
    @DisplayName("含 vbaProject.bin 的文档按「带宏」拒收（415）")
    void rejectsMacro() throws IOException {
        byte[] data = zip("[Content_Types].xml", "<x/>", "word/vbaProject.bin", "MZ...");
        BizException e = assertThrows(BizException.class,
                () -> ArchiveInspector.requireSafeArchive(new ByteArrayInputStream(data), "简历.docx"));
        assertEquals(415, e.getCode());
        assertTrue(e.getMessage().contains("宏"));
    }

    @Test
    @DisplayName("条目名含 ../ 按路径穿越拒收（zip slip）")
    void rejectsZipSlip() throws IOException {
        byte[] data = zip("../../etc/passwd", "x");
        BizException e = assertThrows(BizException.class,
                () -> ArchiveInspector.requireSafeArchive(new ByteArrayInputStream(data), "a.zip"));
        assertEquals(400, e.getCode());
        assertTrue(e.getMessage().contains("非法路径"));
    }

    @Test
    @DisplayName("以 / 开头的绝对路径同样拒收")
    void rejectsAbsolutePath() throws IOException {
        byte[] data = zip("/etc/shadow", "x");
        assertThrows(BizException.class,
                () -> ArchiveInspector.requireSafeArchive(new ByteArrayInputStream(data), "a.zip"));
    }

    @Test
    @DisplayName("空压缩包拒收（415）")
    void rejectsEmptyZip() throws IOException {
        byte[] data = zip();
        BizException e = assertThrows(BizException.class,
                () -> ArchiveInspector.requireSafeArchive(new ByteArrayInputStream(data), "empty.zip"));
        assertEquals(415, e.getCode());
    }

    @Test
    @DisplayName("根本不是 zip 的字节流拒收（415）")
    void rejectsNonZip() {
        assertThrows(BizException.class, () -> ArchiveInspector.requireSafeArchive(
                new ByteArrayInputStream("not a zip".getBytes(StandardCharsets.UTF_8)), "fake.zip"));
    }

    @Test
    @DisplayName("只有 zip/docx/xlsx/pptx 需要开包检查")
    void needsInspectionByExtension() {
        assertTrue(ArchiveInspector.needsInspection("zip"));
        assertTrue(ArchiveInspector.needsInspection("DOCX"));
        assertFalse(ArchiveInspector.needsInspection("pdf"));
        assertFalse(ArchiveInspector.needsInspection(null));
    }
}
