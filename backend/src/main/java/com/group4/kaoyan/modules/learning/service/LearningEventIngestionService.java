package com.group4.kaoyan.modules.learning.service;

import com.group4.kaoyan.modules.learning.dto.LearningEventBatchRequest;
import com.group4.kaoyan.modules.learning.dto.LearningEventBatchResult;
import com.group4.kaoyan.modules.learning.dto.LearningEventCommand;
import com.group4.kaoyan.modules.learning.validator.ClientLearningEventValidator;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.util.List;

@Service
@RequiredArgsConstructor
public class LearningEventIngestionService {

    private final ClientLearningEventValidator validator;
    private final LearningEventService learningEventService;
    private final Clock studyClock;

    @Transactional(rollbackFor = Exception.class)
    public LearningEventBatchResult ingest(Long userId, LearningEventBatchRequest batch) {
        List<ClientLearningEventValidator.Validated> events = validator.validate(userId, batch);
        int accepted = 0;
        int duplicated = 0;
        for (ClientLearningEventValidator.Validated item : events) {
            LearningEventService.RecordResult result = learningEventService.record(
                    new LearningEventCommand(
                            userId,
                            item.event().eventType().trim().toUpperCase(),
                            "CLIENT",
                            item.event().resourceId(),
                            null,
                            item.knowledgePointId(),
                            stringMetadata(item.context().metadata(), "intent"),
                            null,
                            null,
                            "CLIENT:" + item.event().eventId(),
                            item.event().occurredAt()
                                    .atZoneSameInstant(studyClock.getZone())
                                    .toLocalDateTime()),
                    item.context());
            if (result.created()) {
                accepted++;
            } else {
                duplicated++;
            }
        }
        return new LearningEventBatchResult(accepted, duplicated);
    }

    private static String stringMetadata(java.util.Map<String, Object> metadata, String key) {
        Object value = metadata.get(key);
        if (value == null) {
            return null;
        }
        String text = String.valueOf(value).trim();
        return text.isEmpty() || text.length() > 40 ? null : text;
    }
}
