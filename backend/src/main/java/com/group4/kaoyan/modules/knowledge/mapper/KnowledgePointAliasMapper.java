package com.group4.kaoyan.modules.knowledge.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.group4.kaoyan.modules.knowledge.entity.KnowledgePointAlias;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;

import java.util.List;

@Mapper
public interface KnowledgePointAliasMapper extends BaseMapper<KnowledgePointAlias> {

    /**
     * 全部知识点别名，供科目识别做名词匹配。
     *
     * <p>别名表本身很小（每个知识点 0~5 个别名），全量取出后在应用内缓存，
     * 避免每次提问都用 {@code LIKE} 扫表。</p>
     */
    @Select("SELECT id, knowledge_point_id, alias FROM knowledge_point_alias")
    List<KnowledgePointAlias> selectAllAliases();
}
