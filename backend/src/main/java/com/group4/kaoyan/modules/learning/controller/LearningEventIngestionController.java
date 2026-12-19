package com.group4.kaoyan.modules.learning.controller;

import jakarta.validation.Valid;
import com.group4.kaoyan.common.R;
import com.group4.kaoyan.common.security.SecurityUtils;
import com.group4.kaoyan.modules.learning.dto.LearningEventBatchRequest;
import com.group4.kaoyan.modules.learning.dto.LearningEventBatchResult;
import com.group4.kaoyan.modules.learning.service.LearningEventIngestionService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/learning-events")
@RequiredArgsConstructor
public class LearningEventIngestionController {

    private final LearningEventIngestionService ingestionService;

    @PostMapping("/batch")
    public R<LearningEventBatchResult> batch(@Valid @RequestBody LearningEventBatchRequest request) {
        return R.ok(ingestionService.ingest(SecurityUtils.currentUserId(), request));
    }
}
