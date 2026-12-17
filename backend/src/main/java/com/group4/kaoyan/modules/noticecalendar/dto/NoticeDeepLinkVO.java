package com.group4.kaoyan.modules.noticecalendar.dto;

/**
 * 通知详情里的站内跳转（契约《今日页与三条业务线》§3.1）。
 *
 * <p>类型只允许 {@code KNOWLEDGE_POINT / QUESTION / DOCUMENT / TASK / SCHOOL / INTERVIEW} 六种，
 * 路径必须是站内相对路径且与 {@code id} 自洽，前端 {@code resolveDeepLink()} 会再校验一次，
 * 校验不过回落到今日页。本轮只产出 {@code SCHOOL} 一种：通知关联了院校时，
 * {@code id} 是该校一个专业的 ID，路径是 {@code /report/schools/{id}}。</p>
 */
public record NoticeDeepLinkVO(
        String type,
        Long id,
        String path,
        String label) {

    /** 院校跳转：路径与 ID 一一对应，不拼接任何外部地址 */
    public static NoticeDeepLinkVO school(Long schoolMajorId, String schoolName) {
        return new NoticeDeepLinkVO("SCHOOL", schoolMajorId, "/report/schools/" + schoolMajorId,
                schoolName == null ? "查看该院校" : "查看" + schoolName);
    }
}
