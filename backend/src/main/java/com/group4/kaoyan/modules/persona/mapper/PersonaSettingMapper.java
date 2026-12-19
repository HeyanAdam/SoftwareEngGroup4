// [精读] 所属任务：AI 数字人（Mapper：user_persona_setting 按 user_id 单行读写，SQL 在 resources/mapper/persona/PersonaSettingMapper.xml）。
// [精读] 注意：updateByUserId 是全量覆盖六个可配置项，调用方（PersonaSettingsService.saveSettings）必须先查出旧行、把空字段合并成完整值再调，不能只传改动的字段。
package com.group4.kaoyan.modules.persona.mapper;

import com.group4.kaoyan.modules.persona.entity.UserPersonaSetting;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/**
 * 数字人设置 Mapper。按 user_id 单行读写。
 */
@Mapper
public interface PersonaSettingMapper {

    UserPersonaSetting selectByUserId(@Param("userId") Long userId);

    int insert(UserPersonaSetting setting);

    /**
     * 全量覆盖六个可配置项。调用方需保证传入的是合并后的完整值，
     * 避免只改语音开关时把模式清空。
     */
    int updateByUserId(UserPersonaSetting setting);
}