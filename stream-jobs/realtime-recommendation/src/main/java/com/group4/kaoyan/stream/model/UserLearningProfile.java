package com.group4.kaoyan.stream.model;

import java.io.Serializable;

public class UserLearningProfile implements Serializable {

    private Long userId;
    private String subjectCode;
    private Long knowledgePointId;
    private double masteryScore;
    private double confusionScore;
    private int questionCount5m;
    private int wrongCount30m;
    private double correctRate7d;
    private double recommendationClickRate;
    private long lastActiveAt;
    private int profileVersion;
    private Long lastMessageId;
    private boolean recommendationTrigger;

    public UserLearningProfile() {
    }

    public Long getUserId() {
        return userId;
    }

    public void setUserId(Long userId) {
        this.userId = userId;
    }

    public String getSubjectCode() {
        return subjectCode;
    }

    public void setSubjectCode(String subjectCode) {
        this.subjectCode = subjectCode;
    }

    public Long getKnowledgePointId() {
        return knowledgePointId;
    }

    public void setKnowledgePointId(Long knowledgePointId) {
        this.knowledgePointId = knowledgePointId;
    }

    public double getMasteryScore() {
        return masteryScore;
    }

    public void setMasteryScore(double masteryScore) {
        this.masteryScore = masteryScore;
    }

    public double getConfusionScore() {
        return confusionScore;
    }

    public void setConfusionScore(double confusionScore) {
        this.confusionScore = confusionScore;
    }

    public int getQuestionCount5m() {
        return questionCount5m;
    }

    public void setQuestionCount5m(int questionCount5m) {
        this.questionCount5m = questionCount5m;
    }

    public int getWrongCount30m() {
        return wrongCount30m;
    }

    public void setWrongCount30m(int wrongCount30m) {
        this.wrongCount30m = wrongCount30m;
    }

    public double getCorrectRate7d() {
        return correctRate7d;
    }

    public void setCorrectRate7d(double correctRate7d) {
        this.correctRate7d = correctRate7d;
    }

    public double getRecommendationClickRate() {
        return recommendationClickRate;
    }

    public void setRecommendationClickRate(double recommendationClickRate) {
        this.recommendationClickRate = recommendationClickRate;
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

    public Long getLastMessageId() {
        return lastMessageId;
    }

    public void setLastMessageId(Long lastMessageId) {
        this.lastMessageId = lastMessageId;
    }

    public boolean isRecommendationTrigger() {
        return recommendationTrigger;
    }

    public void setRecommendationTrigger(boolean recommendationTrigger) {
        this.recommendationTrigger = recommendationTrigger;
    }
}
