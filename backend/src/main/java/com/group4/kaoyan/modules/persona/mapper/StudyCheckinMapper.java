// [精读] 所属任务：AI 数字人（Mapper：study_checkin，SQL 在 resources/mapper/persona/StudyCheckinMapper.xml；唯一索引 (user_id, checkin_date) 保证一天一行，并发重复插入会抛 DuplicateKeyException 由 Service 兜底）。
// [精读] 易混：selectDatesBetween 只返回日期列（给连续天数计算，不回表取整行）；selectBetween 返回整行（给日历接口）；updateById 同日更新不改 create_time。
package com.group4.kaoyan.modules.persona.mapper;

import com.group4.kaoyan.modules.persona.entity.StudyCheckin;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.time.LocalDate;
import java.util.List;

/**
 * 每日打卡 Mapper。唯一索引 (user_id, checkin_date) 保证一天一行。
 */
@Mapper
public interface StudyCheckinMapper {

    StudyCheckin selectByUserAndDate(@Param("userId") Long userId,
                                     @Param("checkinDate") LocalDate checkinDate);

    /**
     * 区间内的打卡日期，按日期倒序。连续天数只关心"有没有这一天"，
     * 不读整行，减少回表。
     */
    List<LocalDate> selectDatesBetween(@Param("userId") Long userId,
                                       @Param("from") LocalDate from,
                                       @Param("to") LocalDate to);

    /** 区间内的完整打卡记录，按日期倒序，供日历接口使用。 */
    List<StudyCheckin> selectBetween(@Param("userId") Long userId,
                                     @Param("from") LocalDate from,
                                     @Param("to") LocalDate to);

    int insert(StudyCheckin checkin);

    /** 同日重复打卡走更新，不动 create_time。 */
    int updateById(StudyCheckin checkin);
}