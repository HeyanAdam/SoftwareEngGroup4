// [精读] 所属任务：文件分片与断点续传（上传安全校验：压缩包/Office 包内检查）。
// [精读] 文件定位：被 FileService.requireSafeArchiveContent 调用的静态工具；只对 zip/docx/xlsx/pptx 生效（needsInspection）。
// [精读] 三项检查：①宏：条目名以 vbaProject.bin 结尾直接 415；②zip slip：条目名含 ../ 或以 / 开头拒绝；③压缩炸弹：条目数 ≤10000、累计真实解压 ≤200MB、单条目解压量/压缩量 >100 倍拒绝（不信任 entry.getSize，边读边统计）。
// [精读] 调用时机：直传在写 MinIO 之前；分片在合并成完整对象之后（所以 FileService 会在失败时删掉已合并成品）。流会被读到末尾，不能复用同一个 InputStream。
// [精读] 边界：不是杀毒引擎，只能查包结构与宏，不能查恶意文档内容漏洞。
package com.group4.kaoyan.platform.security.upload;

import com.group4.kaoyan.common.BizException;

import java.io.IOException;
import java.io.InputStream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * 压缩包 / Office 文档的内部检查（安全策略第 3、5 条的补充）。
 *
 * <p><b>补的是什么洞</b>：魔数校验只能确认"这确实是个 zip"，但一个 zip 里可以是
 * 带宏的 Word 文档、也可以是"解压后 10GB 的炸弹包"。所以对
 * {@code zip / docx / xlsx / pptx} 还要往里面看一层：</p>
 * <ol>
 *   <li><b>宏检测</b>：OOXML 里只要出现 {@code vbaProject.bin} 就说明带 VBA 宏，
 *       打开文档时可能执行任意代码（这是 Office 钓鱼最常用的手法），直接拒收；</li>
 *   <li><b>压缩炸弹</b>：累计解压大小上限、条目数上限、单条目压缩比上限，
 *       防止"50MB 的包解压出 50GB"把服务器磁盘和内存打满；</li>
 *   <li><b>路径穿越</b>：条目名里出现 {@code ../} 说明解压时会写到目标目录之外，
 *       这类"zip slip"攻击必须拦。</li>
 * </ol>
 *
 * <p><b>局限（如实说明）</b>：这不是杀毒引擎，查不出"内容本身是恶意 PDF/图片漏洞利用"。
 * 真正的病毒扫描需要 ClamAV 之类的引擎，见 {@link MalwareScanner} 的扩展点。</p>
 */
public final class ArchiveInspector {

    /** 累计解压上限：200MB，足够放课件，也远低于磁盘告警线。 */
    public static final long MAX_TOTAL_UNCOMPRESSED = 200L * 1024 * 1024;

    /** 条目数上限：正常 Office 文档几千个条目封顶。 */
    public static final int MAX_ENTRIES = 10000;

    /** 单条目压缩比上限：文本压缩比通常在 10 以内，超过 100 基本就是炸弹。 */
    public static final double MAX_RATIO = 100.0;

    private ArchiveInspector() {
    }

    /** 扩展名是否需要做包内检查。 */
    public static boolean needsInspection(String ext) {
        if (ext == null) {
            return false;
        }
        return switch (ext.toLowerCase()) {
            case "zip", "docx", "xlsx", "pptx" -> true;
            default -> false;
        };
    }

    /**
     * 检查压缩包安全性，不通过直接抛 415/400。
     *
     * <p>注意：调用方传入的流会被读到末尾（需要知道解压大小），
     * 所以必须在"真正上传对象存储之前"用一个新的 InputStream 调用。</p>
     */
    public static void requireSafeArchive(InputStream in, String displayName) {
        String name = displayName == null ? "压缩包" : displayName;
        long totalUncompressed = 0;
        int entries = 0;
        byte[] buffer = new byte[8192];

        try (ZipInputStream zip = new ZipInputStream(in)) {
            ZipEntry entry;
            while ((entry = zip.getNextEntry()) != null) {
                entries++;
                if (entries > MAX_ENTRIES) {
                    throw new BizException(400, name + " 内部条目过多，已拒绝");
                }

                String entryName = entry.getName() == null ? "" : entry.getName().replace('\\', '/');
                // 1. 宏：Office 文档里的 VBA 工程
                if (entryName.toLowerCase().endsWith("vbaproject.bin")) {
                    throw new BizException(415, name + " 含 VBA 宏，出于安全已拒绝上传");
                }
                // 2. zip slip：条目名不允许跳出根目录
                if (entryName.contains("../") || entryName.startsWith("/")) {
                    throw new BizException(400, name + " 内含非法路径，已拒绝");
                }
                if (entry.isDirectory()) {
                    continue;
                }

                // 3. 压缩炸弹：边读边累计真实解压字节数（不信任 entry.getSize()，
                //    它可以被构造为 -1 或伪造值）
                long entryBytes = 0;
                int read;
                while ((read = zip.read(buffer)) > 0) {
                    entryBytes += read;
                    totalUncompressed += read;
                    if (totalUncompressed > MAX_TOTAL_UNCOMPRESSED) {
                        throw new BizException(413, name + " 解压后体积过大，已拒绝");
                    }
                    long compressed = entry.getCompressedSize();
                    if (compressed > 0 && entryBytes > compressed * MAX_RATIO) {
                        throw new BizException(400, name + " 压缩比异常，疑似压缩炸弹，已拒绝");
                    }
                }
                zip.closeEntry();
            }
        } catch (BizException e) {
            throw e;
        } catch (IOException e) {
            // 不是合法 zip：可能是伪装，也可能是损坏文件，一律拒收
            throw new BizException(415, name + " 不是有效的压缩包或已损坏");
        }

        if (entries == 0) {
            throw new BizException(415, name + " 是空压缩包");
        }
    }
}
