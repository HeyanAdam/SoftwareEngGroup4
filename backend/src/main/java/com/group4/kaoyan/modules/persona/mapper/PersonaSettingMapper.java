package com.group4.kaoyan.modules.persona.mapper;

import com.group4.kaoyan.modules.persona.entity.PersonaSetting;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/**
 * 数字人配置 Mapper。按 user_id 单行读写。
 */
@Mapper
public interface PersonaSettingMapper {

    PersonaSetting selectByUserId(@Param("userId") Long userId);

    int insert(PersonaSetting setting);

    /**
     * 全量覆盖三个可配置项。调用方需保证传入的是合并后的完整值，
     * 避免只改语音开关时把模式清空。
     */
    int updateByUserId(PersonaSetting setting);
}