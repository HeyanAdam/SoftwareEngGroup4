package com.group4.kaoyan.stream.function;

import com.group4.kaoyan.stream.model.LearningEvent;
import com.group4.kaoyan.stream.model.UserLearningProfile;
import org.apache.flink.api.common.state.MapState;
import org.apache.flink.api.common.state.MapStateDescriptor;
import org.apache.flink.api.common.state.StateTtlConfig;
import org.apache.flink.api.common.state.ValueState;
import org.apache.flink.api.common.state.ValueStateDescriptor;
import org.apache.flink.api.common.time.Time;
import org.apache.flink.configuration.Configuration;
import org.apache.flink.streaming.api.functions.KeyedProcessFunction;
import org.apache.flink.util.Collector;

public class LearningProfileProcessFunction
        extends KeyedProcessFunction<String, LearningEvent, UserLearningProfile> {

    private final long throttleMillis;
    private transient ValueState<LearningProfileState> profileState;
    private transient MapState<String, Boolean> dedupeState;

    public LearningProfileProcessFunction() {
        this(5_000L);
    }

    public LearningProfileProcessFunction(long throttleMillis) {
        this.throttleMillis = Math.max(0, throttleMillis);
    }

    @Override
    public void open(Configuration parameters) {
        StateTtlConfig profileTtl = StateTtlConfig.newBuilder(Time.days(14))
                .setUpdateType(StateTtlConfig.UpdateType.OnCreateAndWrite)
                .setStateVisibility(StateTtlConfig.StateVisibility.NeverReturnExpired)
                .cleanupInRocksdbCompactFilter(1_000L)
                .build();
        ValueStateDescriptor<LearningProfileState> profileDescriptor =
                new ValueStateDescriptor<>("learning-profile", LearningProfileState.class);
        profileDescriptor.enableTimeToLive(profileTtl);
        profileState = getRuntimeContext().getState(profileDescriptor);

        StateTtlConfig dedupeTtl = StateTtlConfig.newBuilder(Time.hours(1))
                .setUpdateType(StateTtlConfig.UpdateType.OnCreateAndWrite)
                .setStateVisibility(StateTtlConfig.StateVisibility.NeverReturnExpired)
                .build();
        MapStateDescriptor<String, Boolean> dedupeDescriptor =
                new MapStateDescriptor<>("event-dedupe", String.class, Boolean.class);
        dedupeDescriptor.enableTimeToLive(dedupeTtl);
        dedupeState = getRuntimeContext().getMapState(dedupeDescriptor);
    }

    @Override
    public void processElement(LearningEvent event, Context ctx, Collector<UserLearningProfile> out)
            throws Exception {
        if (event == null || event.getUserId() == null || event.getKnowledgePointId() == null
                || event.getEventId() == null || event.getEventId().isBlank()) {
            return;
        }
        if (dedupeState.contains(event.getEventId())) {
            return;
        }
        // MapState 的条目按 eventId 隔离；同一 user+kp 的后续事件仍必须被计算。
        dedupeState.put(event.getEventId(), Boolean.TRUE);

        LearningProfileState state = profileState.value();
        if (state == null) {
            state = new LearningProfileState();
        }
        long now = ctx.timerService().currentProcessingTime();
        ProfileScoring.apply(event, state, now);

        if (state.getLastOutputAt() == 0 || now - state.getLastOutputAt() >= throttleMillis) {
            out.collect(toProfile(event, state, now));
            state.setLastOutputAt(now);
            state.setPendingRecommendationChange(false);
            state.setTimerRegistered(false);
        } else if (!state.isTimerRegistered()) {
            long fireAt = state.getLastOutputAt() + throttleMillis;
            ctx.timerService().registerProcessingTimeTimer(fireAt);
            state.setTimerRegistered(true);
        }
        profileState.update(state);
    }

    @Override
    public void onTimer(long timestamp, OnTimerContext ctx, Collector<UserLearningProfile> out)
            throws Exception {
        LearningProfileState state = profileState.value();
        if (state == null) {
            return;
        }
        LearningEvent latest = new LearningEvent();
        latest.setUserId(ctx.getCurrentKey() == null ? null : parseUserId(ctx.getCurrentKey()));
        latest.setKnowledgePointId(parseKpId(ctx.getCurrentKey()));
        // 定时补发仍使用该用户/知识点画像保存的真实科目，不能把 408 画像写回成数学一。
        latest.setSubjectCode(state.getSubjectCode());
        out.collect(toProfile(latest, state, timestamp));
        state.setLastOutputAt(timestamp);
        state.setPendingRecommendationChange(false);
        state.setTimerRegistered(false);
        profileState.update(state);
    }

    private UserLearningProfile toProfile(LearningEvent event, LearningProfileState state, long now) {
        state.setProfileVersion(state.getProfileVersion() + 1);
        long activeAt = state.getLastActiveAt() > 0 ? state.getLastActiveAt() : now;
        UserLearningProfile profile = new UserLearningProfile();
        profile.setUserId(event.getUserId());
        String subjectCode = state.getSubjectCode() != null
                ? state.getSubjectCode() : event.getSubjectCode();
        profile.setSubjectCode(subjectCode == null ? "MATH1" : subjectCode);
        profile.setKnowledgePointId(event.getKnowledgePointId());
        profile.setMasteryScore(state.getMasteryScore());
        profile.setConfusionScore(state.getConfusionScore());
        profile.setQuestionCount5m(ProfileScoring.countSince(
                state.getQuestionTimestamps(), activeAt - ProfileScoring.FIVE_MINUTES));
        profile.setWrongCount30m(ProfileScoring.countSince(
                state.getWrongTimestamps(), activeAt - ProfileScoring.THIRTY_MINUTES));
        profile.setCorrectRate7d(ProfileScoring.correctRate(state, activeAt));
        profile.setRecommendationClickRate(ProfileScoring.clickRate(state));
        profile.setLastActiveAt(activeAt);
        profile.setProfileVersion(state.getProfileVersion());
        profile.setLastMessageId(state.getLastMessageId());
        profile.setRecommendationTrigger(state.isPendingRecommendationChange());
        return profile;
    }

    private static Long parseUserId(String key) {
        int separator = key == null ? -1 : key.indexOf(':');
        return separator <= 0 ? null : Long.valueOf(key.substring(0, separator));
    }

    private static Long parseKpId(String key) {
        int separator = key == null ? -1 : key.indexOf(':');
        return separator < 0 ? null : Long.valueOf(key.substring(separator + 1));
    }
}
