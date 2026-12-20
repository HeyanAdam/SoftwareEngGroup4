-- 数一与 408 是当前学生端唯一的两个练习题库。
-- 历史导入脚本曾让 408 保持草稿；这里统一发布已导入的正式题源，
-- 让刷题续答与模考组卷使用同一批可用题目。
UPDATE question
SET review_status = 'APPROVED',
    publish_status = 'PUBLISHED'
WHERE subject IN ('数学一', 'CS408')
  AND (review_status <> 'APPROVED' OR publish_status <> 'PUBLISHED');
