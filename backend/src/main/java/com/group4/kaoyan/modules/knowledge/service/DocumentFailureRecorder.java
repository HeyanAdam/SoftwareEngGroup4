package com.group4.kaoyan.modules.knowledge.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.group4.kaoyan.modules.knowledge.KnowledgeConstants;
import com.group4.kaoyan.modules.knowledge.entity.KbDocument;
import com.group4.kaoyan.modules.knowledge.mapper.DocumentMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.LocalDateTime;

/**
 * 文档处理失败的持久化记录。
 *
 * <p>MQ 消费路径把整个流水线放在一个事务里，失败会整体回滚，因此“置 FAILED / 写 error_msg”
 * 不能在同一个事务里做。这里在事务回滚完成之后，用独立事务补写状态：</p>
 * <ul>
 *   <li>原来已是 READY 的文档（重解析/重建向量失败）：保持 READY，旧切片与旧向量继续可检索，
 *       只写入 error_msg 方便运营看到失败原因；</li>
 *   <li>原来不是 READY（首次入库失败）：置 FAILED 并写 error_msg。</li>
 * </ul>
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class DocumentFailureRecorder {

    private final DocumentMapper documentMapper;
    private final PlatformTransactionManager transactionManager;

    /** 记录一次处理失败；若当前存在事务，则在事务回滚完成后执行。 */
    public void record(Long docId, String reason) {
        String brief = reason == null ? "文档处理失败" : (reason.length() <= 1000 ? reason : reason.substring(0, 1000));
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCompletion(int status) {
                    if (status == STATUS_ROLLED_BACK) {
                        apply(docId, brief);
                    }
                }
            });
            return;
        }
        apply(docId, brief);
    }

    private void apply(Long docId, String reason) {
        TransactionTemplate template = new TransactionTemplate(transactionManager);
        template.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        try {
            template.executeWithoutResult(status -> doApply(docId, reason));
        } catch (Exception e) {
            log.warn("写入文档失败状态时出错 docId={}：{}", docId, e.getMessage());
        }
    }

    private void doApply(Long docId, String reason) {
        KbDocument doc = documentMapper.selectById(docId);
        if (doc == null) {
            return;
        }
        boolean hadReadyVersion = KnowledgeConstants.DOC_READY.equals(doc.getStatus());
        documentMapper.update(null, Wrappers.<KbDocument>lambdaUpdate()
                .eq(KbDocument::getId, docId)
                .set(!hadReadyVersion, KbDocument::getStatus, KnowledgeConstants.DOC_FAILED)
                .set(KbDocument::getErrorMsg, reason)
                .set(KbDocument::getUpdateTime, LocalDateTime.now()));
        log.info("文档处理失败已记录 docId={}，保留旧版本={}，原因={}", docId, hadReadyVersion, reason);
    }
}
