package com.group4.kaoyan.modules.recommendation.mapper;

import com.group4.kaoyan.modules.recommendation.entity.UserRecommendation;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 用户推荐 Mapper。
 */
@Mapper
public interface RecommendationMapper {

    UserRecommendation selectById(@Param("id") Long id);

    /**
     * 行锁读取（SELECT ... FOR UPDATE）。接受推荐时用它串行化并发请求：
     * 后到的请求会阻塞到先到者提交，从而读到 ACCEPTED 并直接返回原任务，避免重复建任务。
     */
    UserRecommendation selectByIdForUpdate(@Param("id") Long id);

    /**
     * 查询某用户某场景下仍有效的推荐。
     */
    List<UserRecommendation> selectActiveByUserScene(@Param("userId") Long userId,
                                                     @Param("scene") String scene,
                                                     @Param("now") LocalDateTime now);

    List<UserRecommendation> selectActiveByUserSceneAndKnowledgePoint(
            @Param("userId") Long userId,
            @Param("scene") String scene,
            @Param("knowledgePointId") Long knowledgePointId,
            @Param("now") LocalDateTime now);

    /** 最近活跃画像的知识点，用于让学生端只显示当前学习上下文对应的实时推荐。 */
    Long selectLatestRealtimeKnowledgePointId(@Param("userId") Long userId);

    /** 只返回当前答疑上下文内的有效推荐，避免不同会话串推荐。 */
    List<UserRecommendation> selectActiveByUserSceneAndContext(
            @Param("userId") Long userId,
            @Param("scene") String scene,
            @Param("contextType") String contextType,
            @Param("contextId") Long contextId,
            @Param("now") LocalDateTime now);

    /** 同知识点在 since 之后已有的 ACTIVE/ACCEPTED 推荐数量，用于 24 小时冷却。 */
    int countRecentByKnowledgePoint(@Param("userId") Long userId,
                                    @Param("knowledgePointId") Long knowledgePointId,
                                    @Param("since") LocalDateTime since);

    /** since 之后推荐过的题目 ID，用于 24 小时曝光去重。 */
    List<Long> selectRecentQuestionIds(@Param("userId") Long userId,
                                       @Param("since") LocalDateTime since);

    /** since 之后某个推荐场景推荐过的题目 ID。 */
    List<Long> selectRecentQuestionIdsByScene(@Param("userId") Long userId,
                                              @Param("scene") String scene,
                                              @Param("since") LocalDateTime since);

    /** 新一批实时推荐成功落库后，将同知识点旧卡片标记过期。 */
    int expireActiveRealtimeExcept(@Param("userId") Long userId,
                                   @Param("knowledgePointId") Long knowledgePointId,
                                   @Param("keepIds") List<Long> keepIds);

    /** 当前问题生成新知识点建议后，让该用户旧的新实时建议失效。 */
    int expireActiveRealtimeForUserExcept(@Param("userId") Long userId,
                                          @Param("keepIds") List<Long> keepIds);

    int insert(UserRecommendation rec);

    int updateAccepted(@Param("id") Long id,
                       @Param("userId") Long userId,
                       @Param("taskId") Long taskId);

    int updateDismissed(@Param("id") Long id,
                        @Param("userId") Long userId);
}
