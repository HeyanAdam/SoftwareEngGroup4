package com.group4.kaoyan.stream.function;

import java.io.Serializable;
import java.util.ArrayList;
import java.util.List;

public class LearningProfileState implements Serializable {

    private double masteryScore;
    private double confusionScore;
    private String subjectCode;
    private List<Long> questionTimestamps = new ArrayList<>();
    private List<Long> wrongTimestamps = new ArrayList<>();
    private List<Long> correctTimestamps = new ArrayList<>();
    private int recommendationImpressions;
    private int recommendationClicks;
    private long lastActiveAt;
    private int profileVersion;
    private long lastOutputAt;
    private boolean timerRegistered;
    private boolean pendingRecommendationChange;
    private Long lastMessageId;

    public double getMasteryScore() {
        return masteryScore;
    }

    public void setMasteryScore(double masteryScore) {
        this.masteryScore = masteryScore;
    }

    public double getConfusionScore() {
        return confusionScore;
    }

    public String getSubjectCode() {
        return subjectCode;
    }

    public void setSubjectCode(String subjectCode) {
        this.subjectCode = subjectCode;
    }

    public void setConfusionScore(double confusionScore) {
        this.confusionScore = confusionScore;
    }

    public List<Long> getQuestionTimestamps() {
        return questionTimestamps;
    }

    public void setQuestionTimestamps(List<Long> questionTimestamps) {
        this.questionTimestamps = questionTimestamps;
    }

    public List<Long> getWrongTimestamps() {
        return wrongTimestamps;
    }

    public void setWrongTimestamps(List<Long> wrongTimestamps) {
        this.wrongTimestamps = wrongTimestamps;
    }

    public List<Long> getCorrectTimestamps() {
        return correctTimestamps;
    }

    public void setCorrectTimestamps(List<Long> correctTimestamps) {
        this.correctTimestamps = correctTimestamps;
    }

    public int getRecommendationImpressions() {
        return recommendationImpressions;
    }

    public void setRecommendationImpressions(int recommendationImpressions) {
        this.recommendationImpressions = recommendationImpressions;
    }

    public int getRecommendationClicks() {
        return recommendationClicks;
    }

    public void setRecommendationClicks(int recommendationClicks) {
        this.recommendationClicks = recommendationClicks;
    }

    public long getLastActiveAt() {
        return lastActiveAt;
    }

    public void setLastActiveAt(long lastActiveAt) {
        this.lastActiveAt = lastActiveAt;
    }

    public int getProfileVersion() {
        return profileVersion;
    }

    public void setProfileVersion(int profileVersion) {
        this.profileVersion = profileVersion;
    }

    public long getLastOutputAt() {
        return lastOutputAt;
    }

    public void setLastOutputAt(long lastOutputAt) {
        this.lastOutputAt = lastOutputAt;
    }

    public boolean isTimerRegistered() {
        return timerRegistered;
    }

    public void setTimerRegistered(boolean timerRegistered) {
        this.timerRegistered = timerRegistered;
    }

    public boolean isPendingRecommendationChange() {
        return pendingRecommendationChange;
    }

    public void setPendingRecommendationChange(boolean pendingRecommendationChange) {
        this.pendingRecommendationChange = pendingRecommendationChange;
    }

    public Long getLastMessageId() {
        return lastMessageId;
    }

    public void setLastMessageId(Long lastMessageId) {
        this.lastMessageId = lastMessageId;
    }
}
