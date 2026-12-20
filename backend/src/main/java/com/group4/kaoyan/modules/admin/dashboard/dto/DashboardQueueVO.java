package com.group4.kaoyan.modules.admin.dashboard.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/** 大屏上的单条逻辑队列指标。 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class DashboardQueueVO {

    private String key;
    private String label;
    private String mainQueue;
    private String dlqQueue;
    private Long ready;
    private Long consumers;
    private Long deadLetters;
}
