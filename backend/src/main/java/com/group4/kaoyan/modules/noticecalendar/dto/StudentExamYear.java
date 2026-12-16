package com.group4.kaoyan.modules.noticecalendar.dto;

import lombok.Data;

/** 学生与其备考年份：提醒只发给同一年份的节点，避免把 2027 的日程推给 2028 届。 */
@Data
public class StudentExamYear {

    private Long userId;
    private Integer examYear;
}
