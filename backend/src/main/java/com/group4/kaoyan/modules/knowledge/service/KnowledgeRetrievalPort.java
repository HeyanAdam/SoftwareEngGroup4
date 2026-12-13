package com.group4.kaoyan.modules.knowledge.service;

import java.util.List;

/**
 * 知识检索端口：聊天编排只依赖本接口，不直接依赖 Milvus 实现。
 *
 * <p>真实部署走 {@code RealKnowledgeRetrievalAdapter}（Milvus + Embedding），
 * 无模型电脑走 {@code MockKnowledgeRetrievalAdapter}（固定资料片段），
 * 由 {@code kaoyan.ai.retrieval-provider} 决定注入哪一个。</p>
 */
public interface KnowledgeRetrievalPort {

    /** 检索已发布切片；{@code adminScope} 由调用方显式传入，实现内不得读取登录态。 */
    List<RetrievalService.Retrieved> retrieve(Long kbId, String query, boolean adminScope);

    /** 把命中片段拼成 Prompt 里的资料区。 */
    String buildContext(List<RetrievalService.Retrieved> items);
}