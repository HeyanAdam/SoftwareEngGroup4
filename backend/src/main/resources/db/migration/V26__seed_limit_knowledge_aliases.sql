-- 极限计算相关常用说法，供实时画像和搜索联想稳定映射到“极限的计算”知识点。
INSERT IGNORE INTO knowledge_point_alias (knowledge_point_id, alias)
SELECT id, '洛必达法则' FROM knowledge_point WHERE code = 'KP_MATH1_CALC_003';

INSERT IGNORE INTO knowledge_point_alias (knowledge_point_id, alias)
SELECT id, '洛必达' FROM knowledge_point WHERE code = 'KP_MATH1_CALC_003';

INSERT IGNORE INTO knowledge_point_alias (knowledge_point_id, alias)
SELECT id, '未定式极限' FROM knowledge_point WHERE code = 'KP_MATH1_CALC_003';

INSERT IGNORE INTO knowledge_point_alias (knowledge_point_id, alias)
SELECT id, '极限计算' FROM knowledge_point WHERE code = 'KP_MATH1_CALC_003';
