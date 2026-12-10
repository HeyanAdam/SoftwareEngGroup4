package com.group4.kaoyan.modules.knowledge.service;

import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * 真实检索适配器：直接复用现有 {@link RetrievalService} 的 Milvus 链路。
 * 默认生效（{@code retrieval-provider=real} 或未配置）。
 */
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "kaoyan.ai.retrieval-provider", havingValue = "real", matchIfMissing = true)
public class RealKnowledgeRetrievalAdapter implements KnowledgeRetrievalPort {

    private final RetrievalService retrievalService;

    @Override
    public List<RetrievalService.Retrieved> retrieve(Long kbId, String query, boolean adminScope) {
        return retrievalService.retrieve(kbId, query, adminScope);
    }

    @Override
    public String buildContext(List<RetrievalService.Retrieved> items) {
        return retrievalService.buildContext(items);
    }
}