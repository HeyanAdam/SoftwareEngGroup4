package com.group4.kaoyan.modules.imagequestion.service;

import com.group4.kaoyan.common.BizException;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 题目图片校验：格式、魔数、大小、尺寸四道关卡的边界。 */
class QuestionImageValidatorTest {

    private final QuestionImageValidator validator = new QuestionImageValidator();

    @Test
    void shouldAcceptPngAndReturnSize() throws Exception {
        MockMultipartFile file = image(800, 600, "png");
        QuestionImageValidator.ImageMeta meta = validator.validate(file);
        assertEquals(800, meta.width());
        assertEquals(600, meta.height());
        assertEquals("image/png", meta.contentType());
    }

    @Test
    void shouldAcceptJpeg() throws Exception {
        MockMultipartFile file = image(1200, 900, "jpg");
        assertEquals("image/jpeg", validator.validate(file).contentType());
    }

    @Test
    void shouldRejectFileOver10Mb() {
        byte[] big = new byte[11 * 1024 * 1024];
        big[0] = (byte) 0xFF;
        big[1] = (byte) 0xD8;
        big[2] = (byte) 0xFF;
        MockMultipartFile file = new MockMultipartFile("file", "big.jpg", "image/jpeg", big);
        BizException e = assertThrows(BizException.class, () -> validator.validate(file));
        assertTrue(e.getMessage().contains("10MB"));
    }

    @Test
    void shouldRejectTextDisguisedAsJpeg() {
        MockMultipartFile file = new MockMultipartFile("file", "fake.jpg", "image/jpeg",
                "这不是图片".getBytes(StandardCharsets.UTF_8));
        BizException e = assertThrows(BizException.class, () -> validator.validate(file));
        assertTrue(e.getMessage().contains("JPG / PNG") || e.getMessage().contains("有效的"));
    }

    @Test
    void shouldRejectGifByExtension() {
        byte[] gif = {'G', 'I', 'F', '8', '9', 'a', 0, 0};
        MockMultipartFile file = new MockMultipartFile("file", "a.gif", "image/gif", gif);
        assertThrows(BizException.class, () -> validator.validate(file));
    }

    @Test
    void shouldRejectSvg() {
        byte[] svg = "<svg xmlns=\"http://www.w3.org/2000/svg\"></svg>".getBytes(StandardCharsets.UTF_8);
        MockMultipartFile file = new MockMultipartFile("file", "a.svg", "image/svg+xml", svg);
        assertThrows(BizException.class, () -> validator.validate(file));
    }

    @Test
    void shouldRejectMimeMismatch() throws Exception {
        // 内容是 PNG，声明成 jpeg：下游按 MIME 解码会失败，必须拒绝
        MockMultipartFile file = image(100, 100, "png");
        MockMultipartFile mismatch = new MockMultipartFile("file", "x.jpg", "image/jpeg",
                file.getBytes());
        BizException e = assertThrows(BizException.class, () -> validator.validate(mismatch));
        assertTrue(e.getMessage().contains("不一致"));
    }

    @Test
    void shouldRejectEdgeOver4096() throws Exception {
        MockMultipartFile file = image(4100, 100, "png");
        BizException e = assertThrows(BizException.class, () -> validator.validate(file));
        assertTrue(e.getMessage().contains("4096"));
    }

    @Test
    void shouldRejectEmpty() {
        MockMultipartFile file = new MockMultipartFile("file", "empty.png", "image/png", new byte[0]);
        assertThrows(BizException.class, () -> validator.validate(file));
    }

    @Test
    void shouldDetectMagicBytes() {
        assertEquals("image/jpeg", QuestionImageValidator.detectByMagic(
                new byte[]{(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, 0}));
        assertEquals("image/png", QuestionImageValidator.detectByMagic(
                new byte[]{(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A}));
    }

    private MockMultipartFile image(int width, int height, String format) throws Exception {
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(image, format, out);
        String mime = "jpg".equals(format) ? "image/jpeg" : "image/png";
        String name = "question." + ("jpg".equals(format) ? "jpg" : "png");
        return new MockMultipartFile("file", name, mime, out.toByteArray());
    }
}