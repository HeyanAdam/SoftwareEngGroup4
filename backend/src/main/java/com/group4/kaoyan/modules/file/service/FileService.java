package com.group4.kaoyan.modules.file.service;

import com.group4.kaoyan.common.BizException;
import com.group4.kaoyan.common.R;
import com.group4.kaoyan.common.mybatis.EntityTimestamps;
import com.group4.kaoyan.common.mybatis.PageQuery;
import com.group4.kaoyan.modules.file.entity.FileObject;
import com.group4.kaoyan.modules.file.entity.FileUploadPart;
import com.group4.kaoyan.modules.file.entity.FileUploadSession;
import com.group4.kaoyan.modules.file.mapper.FileObjectMapper;
import com.group4.kaoyan.modules.file.mapper.UploadPartMapper;
import com.group4.kaoyan.modules.file.mapper.UploadSessionMapper;
import com.group4.kaoyan.platform.security.upload.ArchiveInspector;
import com.group4.kaoyan.platform.security.upload.ContentTypes;
import com.group4.kaoyan.platform.security.upload.FileSignatureValidator;
import com.group4.kaoyan.platform.security.upload.MalwareScanner;
import com.group4.kaoyan.platform.storage.StorageService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.util.StringUtils;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.IntStream;

// [精读] 所属任务：文件分片与断点续传（后端核心业务）。
// [精读] 文件定位：文件模块唯一业务实现，负责直传/秒传、分片会话、分片上传、合并、取消、过期清理、下载、删除。
// [精读] 直传链路 upload：场景与 ≤50MB 校验 → 扩展名白名单 → 读前 16 字节魔数校验 → 压缩包/Office 查宏/压缩炸弹/zip slip → 算 SHA-256 → 秒传命中（同用户+同内容+同场景的 READY 文件）直接返回 → 服务端定 Content-Type → 先传 MinIO 再写 file_object（写库失败删对象）。秒传在校验之后，避免绕过本次类型校验或复用别的场景记录。
// [精读] 分片链路：initSession 校验分片大小 1MB~100MB、片数 ≤10000，生成临时前缀 tmp/{scene}/{userId}/{uuid} 存入会话 object_key；uploadPart 每片存为独立对象 p{n} 并 upsert file_upload_part；complete 先 tryStartMerging 抢占合并权 → 校验缺片 → composeObject 合成正式对象 → 合并后再做一次魔数与压缩包校验（分片是绕过直传校验的通道）→ 事务内写 file_object + markCompleted（并检查返回值）→ 提交成功后删除分片对象与分片行。
// [精读] 断点续传关键：init/get/uploadPart 都调用 applyPartProgress 把 uploadedParts 与 missingParts（不落库的响应字段）返回给前端，前端只补缺片。
// [精读] 易混：秒传按 (ownerUserId, sha256, scene) 复用同场景已有 READY 文件（命中前仍会完成本次类型/内容校验）；partHash 只落库不校验；重复 complete 幂等返回已完成文件（且校验 scene 与初始化时一致）；取消与完成都会立即清理 MinIO 分片对象，失败会话保留分片可重试合并、过期后由定时清理兜底（selectExpired 覆盖 INIT/UPLOADING/FAILED）；删除文件先删对象再逻辑删除，避免删对象失败后重试 404。
/**
 * 文件持久化：小文件直传、秒传、分片上传、下载与删除。
 *
 * <p>一致性顺序统一为「先落对象再写库」，写库失败时删对象，绝不出现"有记录没文件"。
 * 分片会话尚未完成时，{@code object_key} 列临时存分片前缀（tmp/{scene}/{userId}/{uuid}），
 * 合并成功后再替换为正式对象键。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class FileService {

    /** 复试训练作答录像/录音场景（浏览器 MediaRecorder 产出 webm/mp4 等媒体文件）。 */
    public static final String INTERVIEW = "interview";

    public static final Set<String> SCENES = Set.of(
            "AVATAR", "QUESTION_IMAGE", "STUDY_MATERIAL", "KNOWLEDGE_DOCUMENT", "CHAT_ATTACHMENT",
            INTERVIEW);

    /**
     * 场景 -> 允许的扩展名白名单。
     *
     * <p>安全修复（2026-12-14）：原实现只校验场景名，不校验文件类型，
     * 而 Content-Type 直接取客户端上传值，可上传 .html / .svg，
     * 再通过预签名 URL 在同一域名下内联渲染，构成存储型 XSS / 钓鱼落地页。</p>
     */
    private static final Map<String, Set<String>> ALLOWED_EXTENSIONS = Map.of(
            "AVATAR", Set.of("png", "jpg", "jpeg", "webp"),
            "QUESTION_IMAGE", Set.of("png", "jpg", "jpeg", "webp"),
            "CHAT_ATTACHMENT", Set.of("png", "jpg", "jpeg", "webp", "pdf"),
            "STUDY_MATERIAL", Set.of("pdf", "doc", "docx", "ppt", "pptx", "xls", "xlsx",
                    "txt", "md", "zip"),
            "KNOWLEDGE_DOCUMENT", Set.of("pdf", "doc", "docx", "ppt", "pptx", "txt", "md", "zip"),
            INTERVIEW, Set.of("webm", "mp4", "wav", "m4a", "mov"));

    /** 拍照搜题题目图片场景（固定值，不接受前端传别的值）。 */
    public static final String QUESTION_IMAGE = "QUESTION_IMAGE";

    private static final long MAX_DIRECT_SIZE = 50L * 1024 * 1024;
    private static final int DEFAULT_PART_SIZE = 5 * 1024 * 1024;
    private static final int MIN_PART_SIZE = 1024 * 1024;
    private static final int MAX_PART_SIZE = 100 * 1024 * 1024;
    private static final int MAX_PART_COUNT = 10000;
    private static final int DOWNLOAD_EXPIRE_MINUTES = 60;

    private final FileObjectMapper fileObjectMapper;
    private final UploadSessionMapper sessionMapper;
    private final UploadPartMapper partMapper;
    private final StorageService storageService;
    /** 仅用于把「写 file_object + markCompleted」放进同一个本地事务；对象存储操作仍在事务外。 */
    private final TransactionTemplate transactionTemplate;
    /** 病毒扫描扩展点：默认是空实现（available=false 时直接跳过，不白读文件）。 */
    private final MalwareScanner malwareScanner;

    // ============ 小文件直传 / 秒传 ============

    // [精读] 直传入口：≤50MB 走这里（超限 413）；filename 只取末尾文件名并截断 255，防路径穿越；hash 算不出来（null）时跳过秒传但不阻断上传。
    public FileObject upload(Long userId, String scene, MultipartFile file) {
        requireScene(scene);
        if (file == null || file.isEmpty()) {
            throw new BizException("上传文件为空");
        }
        if (file.getSize() > MAX_DIRECT_SIZE) {
            throw new BizException(413, "文件超过 50MB，请使用分片上传");
        }
        String filename = safeFilename(file.getOriginalFilename());
        String ext = extensionOf(filename);
        // 先完成本次上传的类型与内容校验：秒传不能绕过扩展名白名单/魔数校验，也不能复用其他场景的记录
        requireAllowedExtension(scene, ext);
        // 安全策略第 3 条：扩展名只是"声明"，必须读文件头确认内容真是这个类型。
        // 否则把 shell.html 改名成 a.png 就能绕过上面的白名单。
        requireMatchingSignature(ext, file);
        // 安全策略第 3 条补充：压缩包/Office 文档还要看包里有没有宏、是不是压缩炸弹
        requireSafeArchiveContent(ext, file, filename);

        // 秒传：同用户同内容同场景已有 READY 文件，直接复用元数据，不再写对象
        String hash = sha256Of(file);
        if (hash != null) {
            FileObject existing = fileObjectMapper.selectByOwnerAndHash(userId, hash, scene);
            if (existing != null) {
                log.info("秒传命中 userId={} fileId={}", userId, existing.getId());
                return existing;
            }
        }

        String objectKey = buildObjectKey(scene, userId, ext);
        // 安全策略第 3 条：Content-Type 由服务端按扩展名决定，不采信客户端声明值。
        // 客户端可声明 text/html 让浏览器把上传的图片当网页渲染（存储型 XSS）。
        String contentType = ContentTypes.of(ext);

        // 先对象后记录：顺序不能反，否则会出现"有记录没文件"
        try (InputStream in = file.getInputStream()) {
            storageService.upload(objectKey, in, file.getSize(), contentType);
        } catch (IOException e) {
            throw new BizException(500, "读取上传文件失败：" + e.getMessage());
        } catch (RuntimeException e) {
            throw new BizException(500, "文件存储失败：" + e.getMessage());
        }

        FileObject record = new FileObject();
        record.setOwnerUserId(userId);
        record.setScene(scene);
        record.setBucketName(bucketName(objectKey));
        record.setObjectKey(objectKey);
        record.setOriginalFilename(filename);
        record.setFileExt(ext);
        record.setContentType(contentType);
        record.setFileSize(file.getSize());
        record.setSha256(hash);
        record.setStatus("READY");
        record.setDeleted(0);
        EntityTimestamps.fillOnInsert(record);
        try {
            fileObjectMapper.insert(record);
        } catch (RuntimeException e) {
            storageService.delete(objectKey);
            throw new BizException(500, "文件元数据写入失败：" + e.getMessage());
        }
        return record;
    }

    public List<FileObject> uploadBatch(Long userId, String scene, MultipartFile[] files) {
        if (files == null || files.length == 0) {
            throw new BizException("上传文件为空");
        }
        List<FileObject> result = new ArrayList<>();
        for (MultipartFile file : files) {
            result.add(upload(userId, scene, file));
        }
        return result;
    }

    // ============ 分片上传 ============

    public record InitSessionCommand(String filename, long fileSize, String contentType,
                                     Integer partSize, String fileHash, String scene) {
    }

    // [精读] 初始化会话：只校验并落库，不接收任何分片；partCount = ceil(fileSize/partSize)，会话有效期 24 小时；object_key 此时存的是临时前缀 tmp/...，合并成功后才替换成正式 key。
    public FileUploadSession initSession(Long userId, InitSessionCommand command) {
        if (command == null) {
            throw new BizException("初始化参数不能为空");
        }
        requireScene(command.scene());
        if (command.fileSize() <= 0) {
            throw new BizException("文件大小不合法");
        }
        int partSize = command.partSize() == null ? DEFAULT_PART_SIZE : command.partSize();
        if (partSize < MIN_PART_SIZE || partSize > MAX_PART_SIZE) {
            throw new BizException("分片大小需在 1MB–100MB 之间");
        }
        int partCount = (int) ((command.fileSize() + partSize - 1) / partSize);
        if (partCount > MAX_PART_COUNT) {
            throw new BizException("分片数量超限，请增大分片大小");
        }
        String filename = safeFilename(command.filename());
        String ext = extensionOf(filename);
        requireAllowedExtension(command.scene(), ext);
        // 分片前缀写在 object_key：完成前它是临时前缀，完成后替换为正式对象键
        String prefix = "tmp/" + command.scene() + "/" + userId + "/" + UUID.randomUUID();

        FileUploadSession session = new FileUploadSession();
        session.setUserId(userId);
        session.setOriginalFilename(filename);
        session.setFileSize(command.fileSize());
        session.setContentType(ContentTypes.of(ext));
        session.setFileHash(command.fileHash());
        session.setPartSize(partSize);
        session.setPartCount(partCount);
        session.setUploadedCount(0);
        session.setBucketName(bucketName(prefix));
        session.setObjectKey(prefix);
        session.setStatus(FileUploadSession.STATUS_INIT);
        session.setExpiresAt(LocalDateTime.now().plusHours(24));
        EntityTimestamps.fillOnInsert(session);
        sessionMapper.insert(session);
        log.info("初始化上传会话 sessionId={} fileSize={} partCount={}", session.getId(),
                command.fileSize(), partCount);
        return applyPartProgress(session, List.of());
    }

    public FileUploadSession getSession(Long userId, Long sessionId) {
        FileUploadSession session = requireSession(userId, sessionId);
        return applyPartProgress(session, partMapper.selectUploadedNumbers(sessionId));
    }

    // [精读] 分片上传：只有 INIT/UPLOADING 状态可传；分片序号必须在 1..partCount；分片字节数必须严格等于期望值（前 n-1 片=partSize，最后一片=剩余字节）；上传失败/写库失败都会删除刚写入的分片对象，允许前端重传。
    public FileUploadSession uploadPart(Long userId, Long sessionId, Integer partNumber,
                                        MultipartFile part, String partHash) {
        FileUploadSession session = requireSession(userId, sessionId);
        if (!FileUploadSession.STATUS_INIT.equals(session.getStatus())
                && !FileUploadSession.STATUS_UPLOADING.equals(session.getStatus())) {
            throw new BizException(409, "当前会话状态不允许上传分片：" + session.getStatus());
        }
        if (partNumber == null || partNumber < 1 || partNumber > session.getPartCount()) {
            throw new BizException(400, "分片序号越界");
        }
        if (part == null || part.isEmpty()) {
            throw new BizException("分片内容为空");
        }
        long expected = expectedPartSize(session, partNumber);
        if (part.getSize() != expected) {
            throw new BizException(400, "分片大小不符，期望 " + expected + " 字节");
        }

        String objectKey = session.getObjectKey() + "/p" + partNumber;
        try (InputStream in = part.getInputStream()) {
            storageService.uploadPart(objectKey, in, part.getSize(),
                    part.getContentType() == null ? "application/octet-stream" : part.getContentType());
        } catch (IOException e) {
            throw new BizException(500, "读取分片失败：" + e.getMessage());
        }

        FileUploadPart record = new FileUploadPart();
        record.setSessionId(sessionId);
        record.setPartNumber(partNumber);
        record.setPartSize((int) part.getSize());
        record.setPartHash(partHash);
        record.setBucketName(session.getBucketName());
        record.setObjectKey(objectKey);
        record.setStatus(FileUploadPart.STATUS_UPLOADED);
        EntityTimestamps.fillOnInsert(record);
        try {
            partMapper.upsertPart(record);
        } catch (RuntimeException e) {
            // 写库失败时删掉刚上传的分片，允许前端重传
            storageService.delete(objectKey);
            throw new BizException(500, "分片记录写入失败：" + e.getMessage());
        }

        List<Integer> uploadedParts = partMapper.selectUploadedNumbers(sessionId);
        sessionMapper.updateProgress(sessionId, uploadedParts.size(), FileUploadSession.STATUS_UPLOADING);
        session.setUploadedCount(uploadedParts.size());
        session.setStatus(FileUploadSession.STATUS_UPLOADING);
        return applyPartProgress(session, uploadedParts);
    }

    // [精读] 合并流程：⓪scene 必须与 initSession 时一致（tmp 前缀）且扩展名在白名单内；①已完成则按正式 object_key 幂等返回旧文件；②缺片返回 409 与缺失序号；③tryStartMerging 原子抢占合并权（允许 INIT/UPLOADING/FAILED，失败会话保留分片可重试）防并发重复合并；④MinIO composeObject 按序号合并分片；⑤合并后再次魔数+压缩包安全校验（失败删成品并置 FAILED）；⑥事务内写 file_object 与 markCompleted（检查返回值，失败同样删成品并置 FAILED）；⑦提交成功后清理分片对象与分片行。
    public FileObject complete(Long userId, Long sessionId, String scene) {
        FileUploadSession session = requireSession(userId, sessionId);
        requireScene(scene);
        String ext = extensionOf(session.getOriginalFilename());
        // 场景必须与 initSession 时一致（object_key 的 tmp/{scene}/{userId}/ 前缀就是初始化场景），防止换场景完成合并
        requireSceneMatchesSession(session, scene, userId);
        requireAllowedExtension(scene, ext);
        if (FileUploadSession.STATUS_COMPLETED.equals(session.getStatus())
                && session.getObjectKey() != null && !session.getObjectKey().startsWith("tmp/")) {
            // 重复 complete：按已完成的对象键找回记录，不重复合并
            FileObject done = fileObjectMapper.selectByOwnerAndKey(userId, session.getObjectKey());
            if (done != null) {
                return done;
            }
        }
        List<Integer> uploadedParts = partMapper.selectUploadedNumbers(sessionId);
        List<Integer> missingParts = missingPartsOf(session, uploadedParts);
        if (!missingParts.isEmpty()) {
            throw new BizException(409, "分片未上传完整：" + uploadedParts.size() + "/"
                    + session.getPartCount() + "，缺少分片：" + joinParts(missingParts));
        }
        // 只有一个请求能把会话推进到 MERGING，避免并发下重复合并
        if (sessionMapper.tryStartMerging(sessionId) == 0) {
            throw new BizException(409, "会话正在合并或已完成，请勿重复提交");
        }

        String finalKey = buildObjectKey(scene, userId, ext);
        List<String> partKeys = new ArrayList<>();
        for (FileUploadPart part : partMapper.selectBySession(sessionId)) {
            if (FileUploadPart.STATUS_UPLOADED.equals(part.getStatus())) {
                partKeys.add(part.getObjectKey());
            }
        }
        try {
            storageService.compose(finalKey, partKeys, session.getContentType());
        } catch (RuntimeException e) {
            sessionMapper.updateStatus(sessionId, FileUploadSession.STATUS_FAILED);
            // 分片保留，前端可重试合并
            throw new BizException(500, "分片合并失败：" + e.getMessage());
        }

        // 安全策略第 3 条：分片是绕过直传校验的通道，合并后必须再验一次文件头。
        // 只读前 16 字节就关闭流，不会把整个文件拉下来。
        try {
            requireMatchingSignature(ext, finalKey);
            // 压缩包类还要复查包内结构（宏 / 压缩炸弹 / zip slip）
            requireSafeArchiveContent(ext, finalKey, session.getOriginalFilename());
        } catch (RuntimeException e) {
            // 合并出来的对象是不合规内容（或读不回来），必须立刻删掉，不能留在存储里
            storageService.delete(finalKey);
            sessionMapper.updateStatus(sessionId, FileUploadSession.STATUS_FAILED);
            throw new BizException(400, "文件内容与扩展名不符，已拒绝：" + e.getMessage());
        }

        FileObject file = new FileObject();
        file.setOwnerUserId(userId);
        file.setScene(scene);
        file.setBucketName(bucketName(finalKey));
        file.setObjectKey(finalKey);
        file.setOriginalFilename(session.getOriginalFilename());
        file.setFileExt(ext);
        file.setContentType(session.getContentType());
        file.setFileSize(session.getFileSize());
        file.setSha256(session.getFileHash());
        file.setStatus("READY");
        file.setDeleted(0);
        EntityTimestamps.fillOnInsert(file);
        try {
            // 两步写库要么都成功要么都回滚：避免「有 file_object 记录但会话未完成」的中间态
            transactionTemplate.execute(status -> {
                fileObjectMapper.insert(file);
                if (sessionMapper.markCompleted(sessionId, finalKey) == 0) {
                    // 会话状态被并发改变（正常流程下不会发生：tryStartMerging 已抢占 MERGING）
                    throw new BizException(409, "会话状态已变化，合并结果已放弃");
                }
                return null;
            });
        } catch (BizException e) {
            // 事务已回滚：删掉成品对象，不覆盖会话当前状态
            deleteObjectQuietly(finalKey);
            throw e;
        } catch (RuntimeException e) {
            deleteObjectQuietly(finalKey);
            sessionMapper.updateStatus(sessionId, FileUploadSession.STATUS_FAILED);
            throw new BizException(500, "文件记录写入失败：" + e.getMessage());
        }
        // 合并成功后立即清理 tmp 前缀下的分片对象与分片行，避免长期占用对象存储
        removePartsQuietly(sessionId);
        log.info("分片合并完成 sessionId={} fileId={} size={}", sessionId, file.getId(), file.getFileSize());
        return file;
    }

    // [精读] 取消：只有 INIT/UPLOADING/FAILED 能取消成功（MERGING 正在合并，不允许取消），置 CANCELLED 后立即删除分片对象与分片记录行。
    public void cancelSession(Long userId, Long sessionId) {
        FileUploadSession session = requireSession(userId, sessionId);
        if (sessionMapper.cancel(sessionId) == 0) {
            throw new BizException(409, "当前会话状态不允许取消：" + session.getStatus());
        }
        removePartsQuietly(sessionId);
    }

    // ============ 查询 / 下载 / 删除 ============

    public R.PageData<FileObject> list(Long userId, String scene, long pageNum, long pageSize) {
        PageQuery page = PageQuery.of(pageNum, pageSize);
        long total = fileObjectMapper.countPage(userId, scene);
        List<FileObject> records = fileObjectMapper.selectPage(userId, scene, page.getOffset(), page.getLimit());
        return R.PageData.of(total, records, pageNum, pageSize);
    }

    public List<FileObject> batch(Long userId, List<Long> ids) {
        if (ids == null || ids.isEmpty()) {
            return List.of();
        }
        List<Long> safe = ids.size() > 100 ? ids.subList(0, 100) : ids;
        return fileObjectMapper.selectByIds(userId, safe);
    }

    public String downloadUrl(Long userId, Long fileId) {
        FileObject file = requireReadyFile(userId, fileId);
        return storageService.presignedGet(file.getObjectKey(), DOWNLOAD_EXPIRE_MINUTES);
    }

    public void delete(Long userId, Long fileId) {
        FileObject file = requireReadyFile(userId, fileId);
        // 先删对象再逻辑删除：删除对象失败时记录仍在可重试；MinIO 删除不存在的对象也返回成功，重试安全
        storageService.delete(file.getObjectKey());
        if (fileObjectMapper.logicDelete(fileId, userId) == 0) {
            throw new BizException(404, "文件不存在");
        }
    }

    public FileObject getOwned(Long userId, Long fileId) {
        FileObject file = fileObjectMapper.selectByIdForOwner(fileId, userId);
        if (file == null) {
            throw new BizException(404, "文件不存在");
        }
        return file;
    }

    // [精读] 过期清理（UploadCleanupJob 每 10 分钟触发）：查 INIT/UPLOADING/FAILED 且 expires_at 已过的会话，逐个删 MinIO 分片对象 → 删分片行 → cancel 会话；单条异常只 warn，下一轮重试。
    /**
     * 清理过期上传会话：取消会话并删除分片对象。
     * 按 id 逐条处理，重复执行无副作用（已取消/已完成的不再被选中）。
     */
    public int cleanupExpiredSessions(int limit) {
        List<FileUploadSession> expired = sessionMapper.selectExpired(limit);
        int handled = 0;
        for (FileUploadSession session : expired) {
            try {
                for (FileUploadPart part : partMapper.selectBySession(session.getId())) {
                    storageService.delete(part.getObjectKey());
                }
                partMapper.deleteBySession(session.getId());
                if (sessionMapper.cancel(session.getId()) > 0) {
                    handled++;
                }
            } catch (Exception e) {
                // 单条失败不影响其他会话，下一轮继续
                log.warn("清理上传会话 {} 失败：{}", session.getId(), e.getMessage());
            }
        }
        return handled;
    }

    /**
     * 尽力清理分片对象与分片记录行：单个对象删除失败只告警，不阻断取消/完成主流程。
     * 分片对象在 tmp 前缀下，若残留不会被搜索/下载引用，但会占用对象存储。
     */
    private void removePartsQuietly(Long sessionId) {
        try {
            List<FileUploadPart> parts = partMapper.selectBySession(sessionId);
            if (parts != null) {
                for (FileUploadPart part : parts) {
                    try {
                        storageService.delete(part.getObjectKey());
                    } catch (RuntimeException e) {
                        log.warn("删除分片对象失败 sessionId={} key={}：{}",
                                sessionId, part.getObjectKey(), e.getMessage());
                    }
                }
            }
            partMapper.deleteBySession(sessionId);
        } catch (RuntimeException e) {
            log.warn("清理上传分片失败 sessionId={}：{}", sessionId, e.getMessage());
        }
    }

    private void deleteObjectQuietly(String objectKey) {
        try {
            storageService.delete(objectKey);
        } catch (RuntimeException e) {
            log.warn("删除合并成品对象失败 key={}：{}", objectKey, e.getMessage());
        }
    }

    private FileObject requireReadyFile(Long userId, Long fileId) {
        FileObject file = getOwned(userId, fileId);
        if (!"READY".equals(file.getStatus())) {
            throw new BizException(409, "文件不可用：" + file.getStatus());
        }
        return file;
    }

    private FileUploadSession requireSession(Long userId, Long sessionId) {
        FileUploadSession session = sessionMapper.selectByIdForUser(sessionId, userId);
        if (session == null) {
            throw new BizException(404, "上传会话不存在");
        }
        return session;
    }

    // ============ 内部工具 ============

    // [精读] 断点续传响应协议：uploadedParts/missingParts 不是数据库列，只是返回给前端的临时字段，initSession / getSession / uploadPart 都经过这里计算。
    /**
     * 把数据库中的分片明细写到会话响应里。前端据此补传具体序号，
     * 不再依赖“数量相等”猜测缺哪一片。
     */
    private FileUploadSession applyPartProgress(FileUploadSession session, List<Integer> uploadedParts) {
        List<Integer> uploaded = uploadedParts == null ? List.of() : List.copyOf(uploadedParts);
        session.setUploadedParts(uploaded);
        session.setMissingParts(missingPartsOf(session, uploaded));
        session.setUploadedCount(uploaded.size());
        return session;
    }

    // [精读] 缺片 = [1..partCount] 减去已上传序号集合，返回完整差集（不止数量），前端按这些序号精确补片。
    private List<Integer> missingPartsOf(FileUploadSession session, List<Integer> uploadedParts) {
        Set<Integer> uploaded = Set.copyOf(uploadedParts);
        return IntStream.rangeClosed(1, session.getPartCount())
                .filter(part -> !uploaded.contains(part))
                .boxed()
                .toList();
    }

    private String joinParts(List<Integer> parts) {
        int shown = Math.min(parts.size(), 12);
        String text = parts.subList(0, shown).stream()
                .map(String::valueOf)
                .collect(java.util.stream.Collectors.joining(","));
        return parts.size() > shown ? text + " 等 " + parts.size() + " 片" : text;
    }

    private void requireScene(String scene) {
        if (scene == null || !SCENES.contains(scene)) {
            throw new BizException(400, "文件场景非法：" + scene);
        }
    }

    /** complete 传入的 scene 必须与初始化时一致：未完成会话看 tmp/{scene}/{userId}/ 前缀，已完成会话看正式键 {scene}/{userId}/ 前缀。 */
    private static void requireSceneMatchesSession(FileUploadSession session, String scene, Long userId) {
        String key = session.getObjectKey();
        String prefix = FileUploadSession.STATUS_COMPLETED.equals(session.getStatus())
                ? scene + "/" + userId + "/"
                : "tmp/" + scene + "/" + userId + "/";
        if (key == null || !key.startsWith(prefix)) {
            throw new BizException(400, "上传场景与初始化时不一致");
        }
    }

    /** 扩展名白名单校验，拦截 html/svg/js 等可被浏览器执行的类型。 */
    private void requireAllowedExtension(String scene, String ext) {
        Set<String> allowed = ALLOWED_EXTENSIONS.get(scene);
        if (allowed == null) {
            throw new BizException(400, "文件场景非法：" + scene);
        }
        if (ext == null || !allowed.contains(ext)) {
            throw new BizException(415, "不支持的文件类型，允许：" + String.join("/", allowed));
        }
    }

    /**
     * 魔数校验（直传版）：读文件头，确认内容与扩展名一致。
     *
     * <p>单独抽出来是因为直传和分片合并两条路径都要用，且校验口径必须完全一致。</p>
     */
    private void requireMatchingSignature(String ext, MultipartFile file) {
        byte[] head;
        try (InputStream in = file.getInputStream()) {
            head = in.readNBytes(FileSignatureValidator.HEAD_LENGTH);
        } catch (IOException e) {
            throw new BizException(400, "读取文件内容失败：" + e.getMessage());
        }
        requireSignature(ext, head);
    }

    /** 魔数校验（分片合并版）：合并后从对象存储读回前 16 字节。 */
    private void requireMatchingSignature(String ext, String objectKey) {
        byte[] head;
        try (InputStream in = storageService.download(objectKey)) {
            head = in.readNBytes(FileSignatureValidator.HEAD_LENGTH);
        } catch (IOException e) {
            throw new BizException(400, "读取合并文件失败：" + e.getMessage());
        }
        requireSignature(ext, head);
    }

    /** 与扩展名不匹配时统一报 415，避免把"是不是合法图片"的探测结果暴露成不同错误码。 */
    private void requireSignature(String ext, byte[] head) {
        if (!FileSignatureValidator.matches(ext, head)) {
            throw new BizException(415, "文件内容与扩展名 ." + ext + " 不符");
        }
    }

    /**
     * 压缩包/Office 文档的包内检查 + 病毒扫描（直传版）。
     *
     * <p>两种情况才读全文：扩展名是 zip/docx/xlsx/pptx（要查宏与压缩炸弹），
     * 或者项目接入真的扫描引擎（{@code malwareScanner.available()}）。其余直接跳过，
     * 不为了"看起来严格"白读一遍几十 MB 的图片。</p>
     */
    private void requireSafeArchiveContent(String ext, MultipartFile file, String filename) {
        boolean inspectArchive = ArchiveInspector.needsInspection(ext);
        if (!inspectArchive && !malwareScanner.available()) {
            return;
        }
        if (inspectArchive) {
            try (InputStream in = file.getInputStream()) {
                ArchiveInspector.requireSafeArchive(in, filename);
            } catch (IOException e) {
                throw new BizException(400, "读取压缩包失败：" + e.getMessage());
            }
        }
        if (malwareScanner.available()) {
            try (InputStream in = file.getInputStream()) {
                String threat = malwareScanner.scan(in, filename);
                if (threat != null) {
                    throw new BizException(415, "文件未通过安全扫描：" + threat);
                }
            } catch (IOException e) {
                throw new BizException(400, "读取文件失败：" + e.getMessage());
            }
        }
    }

    /** 压缩包/Office 文档的包内检查 + 病毒扫描（分片合并版，从对象存储读回）。 */
    private void requireSafeArchiveContent(String ext, String objectKey, String filename) {
        boolean inspectArchive = ArchiveInspector.needsInspection(ext);
        if (!inspectArchive && !malwareScanner.available()) {
            return;
        }
        if (inspectArchive) {
            try (InputStream in = storageService.download(objectKey)) {
                ArchiveInspector.requireSafeArchive(in, filename);
            } catch (IOException e) {
                throw new BizException(400, "读取合并后的压缩包失败：" + e.getMessage());
            }
        }
        if (malwareScanner.available()) {
            try (InputStream in = storageService.download(objectKey)) {
                String threat = malwareScanner.scan(in, filename);
                if (threat != null) {
                    throw new BizException(415, "文件未通过安全扫描：" + threat);
                }
            } catch (IOException e) {
                throw new BizException(400, "读取合并后的文件失败：" + e.getMessage());
            }
        }
    }

    // [精读] 分片大小规则：非最后一片固定 partSize；最后一片 = fileSize - partSize*(partCount-1)，所以最后一片可以小于 partSize 但必须精确匹配。
    private long expectedPartSize(FileUploadSession session, int partNumber) {
        if (partNumber < session.getPartCount()) {
            return session.getPartSize();
        }
        return session.getFileSize() - (long) session.getPartSize() * (session.getPartCount() - 1);
    }

    private String buildObjectKey(String scene, Long userId, String ext) {
        LocalDate today = LocalDate.now();
        String datePath = today.format(DateTimeFormatter.ofPattern("yyyy/MM"));
        return scene + "/" + userId + "/" + datePath + "/" + UUID.randomUUID()
                + (ext == null ? "" : "." + ext);
    }

    private String bucketName(String objectKey) {
        return storageService.bucketName();
    }

    private static String safeFilename(String filename) {
        String name = filename == null || filename.isBlank() ? "unnamed" : filename.trim();
        name = name.replace('\\', '/');
        if (name.contains("/")) {
            name = name.substring(name.lastIndexOf('/') + 1);
        }
        return name.length() > 255 ? name.substring(0, 255) : name;
    }

    private static String extensionOf(String filename) {
        String ext = StringUtils.getFilenameExtension(filename);
        if (ext == null || ext.isBlank()) {
            return null;
        }
        ext = ext.toLowerCase();
        return ext.length() > 16 ? ext.substring(0, 16) : ext;
    }

    private static String sha256Of(MultipartFile file) {
        try (InputStream in = file.getInputStream()) {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            try (DigestInputStream dis = new DigestInputStream(in, digest)) {
                byte[] buffer = new byte[8192];
                while (dis.read(buffer) != -1) {
                    // 读完即可，摘要由 DigestInputStream 累积
                }
            }
            byte[] hash = digest.digest();
            StringBuilder hex = new StringBuilder(hash.length * 2);
            for (byte b : hash) {
                hex.append(String.format("%02x", b));
            }
            return hex.toString();
        } catch (Exception e) {
            log.warn("计算文件摘要失败：{}", e.getMessage());
            return null;
        }
    }
}
