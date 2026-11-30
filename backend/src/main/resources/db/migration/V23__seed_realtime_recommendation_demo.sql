-- ============================================================================
-- 实时推荐演示数据（成员 E 验收依赖）
-- 内容：数据结构基础 / 栈与队列两个知识点 + 5 道已审核已发布题目 + 别名
-- 目的：让「什么是数据结构」「栈和队列的区别」等真实提问能命中题库，
--      从而生成 QUESTION 推荐并打开练习弹窗，而不是永远退化成知识梳理任务。
-- 注意：全部 INSERT IGNORE，重复执行不会产生重复数据。
-- ============================================================================

INSERT IGNORE INTO knowledge_point (code, subject, name, description, exam_requirement, difficulty, sort, status)
VALUES
('KP_DS_BASIC_001', '专业课', '数据结构基础',
 '数据的逻辑结构、存储结构及其运算；线性结构与非线性结构的区别。',
 '掌握数据结构基本概念与分类', 'EASY', 10, 1),
('KP_DS_STACKQUEUE_001', '专业课', '栈与队列',
 '栈后进先出、队列先进先出，二者都是操作受限的线性表。',
 '掌握栈和队列的特性、存储与典型应用', 'EASY', 11, 1);

INSERT IGNORE INTO knowledge_point_alias (knowledge_point_id, alias)
SELECT id, '数据结构' FROM knowledge_point WHERE code = 'KP_DS_BASIC_001';
INSERT IGNORE INTO knowledge_point_alias (knowledge_point_id, alias)
SELECT id, '线性存储' FROM knowledge_point WHERE code = 'KP_DS_BASIC_001';
INSERT IGNORE INTO knowledge_point_alias (knowledge_point_id, alias)
SELECT id, '非线性存储' FROM knowledge_point WHERE code = 'KP_DS_BASIC_001';
INSERT IGNORE INTO knowledge_point_alias (knowledge_point_id, alias)
SELECT id, '线性结构' FROM knowledge_point WHERE code = 'KP_DS_BASIC_001';
INSERT IGNORE INTO knowledge_point_alias (knowledge_point_id, alias)
SELECT id, '非线性结构' FROM knowledge_point WHERE code = 'KP_DS_BASIC_001';
INSERT IGNORE INTO knowledge_point_alias (knowledge_point_id, alias)
SELECT id, '栈' FROM knowledge_point WHERE code = 'KP_DS_STACKQUEUE_001';
INSERT IGNORE INTO knowledge_point_alias (knowledge_point_id, alias)
SELECT id, '队列' FROM knowledge_point WHERE code = 'KP_DS_STACKQUEUE_001';
INSERT IGNORE INTO knowledge_point_alias (knowledge_point_id, alias)
SELECT id, '栈和队列' FROM knowledge_point WHERE code = 'KP_DS_STACKQUEUE_001';
INSERT IGNORE INTO knowledge_point_alias (knowledge_point_id, alias)
SELECT id, '栈和队列的区别' FROM knowledge_point WHERE code = 'KP_DS_STACKQUEUE_001';

INSERT IGNORE INTO question
(question_code, subject, type, difficulty, stem, options_json, answer, explanation,
 source_name, review_status, publish_status)
VALUES
('Q_DS_BASIC_001', '专业课', 'SINGLE_CHOICE', 'EASY',
 '下列数据结构中，属于线性结构的是：',
 '{"A":"线性表","B":"二叉树","C":"图","D":"堆"}', 'A',
 '线性表中的元素之间是一对一的线性关系；二叉树、图、堆都属于非线性结构。',
 'AI 教研组', 'APPROVED', 'PUBLISHED'),
('Q_DS_BASIC_002', '专业课', 'SINGLE_CHOICE', 'MEDIUM',
 '下列关于线性存储和非线性存储的说法，正确的是：',
 '{"A":"线性结构只能采用顺序存储","B":"非线性结构的元素之间不存在一对一关系","C":"链式存储一定比顺序存储节省空间","D":"栈和队列都属于非线性结构"}', 'B',
 '非线性结构中元素之间存在一对多或多对多关系；线性结构既可采用顺序存储也可采用链式存储，栈和队列都是线性结构。',
 'AI 教研组', 'APPROVED', 'PUBLISHED'),
('Q_DS_STACKQUEUE_001', '专业课', 'SINGLE_CHOICE', 'EASY',
 '栈的最主要特点是：',
 '{"A":"先进先出","B":"后进先出","C":"随机存取","D":"按优先级出栈"}', 'B',
 '栈只允许在栈顶插入和删除，因此最后入栈的元素最先出栈。',
 'AI 教研组', 'APPROVED', 'PUBLISHED'),
('Q_DS_STACKQUEUE_002', '专业课', 'SINGLE_CHOICE', 'EASY',
 '队列的最主要特点是：',
 '{"A":"先进先出","B":"后进先出","C":"只能在栈顶操作","D":"元素可以随机访问"}', 'A',
 '队列在队尾入队、队头出队，先进入队列的元素先离开。',
 'AI 教研组', 'APPROVED', 'PUBLISHED'),
('Q_DS_STACKQUEUE_003', '专业课', 'SINGLE_CHOICE', 'MEDIUM',
 '栈和队列的共同点是：',
 '{"A":"都是非线性结构","B":"都允许在任意位置插入删除","C":"都是操作受限的线性表","D":"都采用先进先出原则"}', 'C',
 '栈和队列都只允许在端点进行插入和删除，属于操作受限的线性表；区别在栈后进先出、队列先进先出。',
 'AI 教研组', 'APPROVED', 'PUBLISHED');

INSERT IGNORE INTO question_knowledge_point (question_id, knowledge_point_id, relation_type, weight)
SELECT q.id, k.id, 'PRIMARY', 1
FROM question q
JOIN knowledge_point k ON k.code = 'KP_DS_BASIC_001'
WHERE q.question_code IN ('Q_DS_BASIC_001', 'Q_DS_BASIC_002');

INSERT IGNORE INTO question_knowledge_point (question_id, knowledge_point_id, relation_type, weight)
SELECT q.id, k.id, 'PRIMARY', 1
FROM question q
JOIN knowledge_point k ON k.code = 'KP_DS_STACKQUEUE_001'
WHERE q.question_code IN ('Q_DS_STACKQUEUE_001', 'Q_DS_STACKQUEUE_002', 'Q_DS_STACKQUEUE_003');
