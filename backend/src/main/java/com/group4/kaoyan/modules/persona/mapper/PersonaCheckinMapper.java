package com.group4.kaoyan.modules.persona.mapper;

import com.group4.kaoyan.modules.persona.entity.PersonaCheckin;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.time.LocalDate;
import java.util.List;

/**
 * 数字人打卡 Mapper。查询一律按 user_id 收敛，不提供跨用户查询。
 */
@Mapper
public interface PersonaCheckinMapper {

    PersonaCheckin selectByUserAndDate(@Param("userId") Long userId,
                                       @Param("checkinDate") LocalDate checkinDate);

    /** 取指定日期之后（含当天）的全部打卡记录，用于计算连续天数与本月天数。 */
    List<PersonaCheckin> selectSince(@Param("userId") Long userId,
                                     @Param("fromDate") LocalDate fromDate);

    int countByUser(@Param("userId") Long userId);

    int insert(PersonaCheckin checkin);
}