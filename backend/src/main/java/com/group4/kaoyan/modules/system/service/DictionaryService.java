package com.group4.kaoyan.modules.system.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.group4.kaoyan.common.BizException;
import com.group4.kaoyan.common.ErrorCode;
import com.group4.kaoyan.modules.system.dto.DictItemRequest;
import com.group4.kaoyan.modules.system.dto.DictTypeRequest;
import com.group4.kaoyan.modules.system.entity.SysDictItem;
import com.group4.kaoyan.modules.system.entity.SysDictType;
import com.group4.kaoyan.modules.system.mapper.SysDictItemMapper;
import com.group4.kaoyan.modules.system.mapper.SysDictTypeMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
@RequiredArgsConstructor
public class DictionaryService {

    private final SysDictTypeMapper typeMapper;
    private final SysDictItemMapper itemMapper;

    public List<SysDictItem> enabledItems(String dictType) {
        requireEnabledType(dictType);
        return itemMapper.selectList(Wrappers.<SysDictItem>lambdaQuery()
                .eq(SysDictItem::getDictType, dictType.trim())
                .eq(SysDictItem::getStatus, 1)
                .eq(SysDictItem::getDeleted, 0)
                .orderByAsc(SysDictItem::getSortNo)
                .orderByAsc(SysDictItem::getId));
    }

    public List<SysDictType> listTypes() {
        return typeMapper.selectList(Wrappers.<SysDictType>lambdaQuery()
                .eq(SysDictType::getDeleted, 0)
                .orderByAsc(SysDictType::getId));
    }

    public List<SysDictItem> listItems(String dictType) {
        return itemMapper.selectList(Wrappers.<SysDictItem>lambdaQuery()
                .eq(SysDictItem::getDictType, dictType)
                .eq(SysDictItem::getDeleted, 0)
                .orderByAsc(SysDictItem::getSortNo)
                .orderByAsc(SysDictItem::getId));
    }

    public SysDictType createType(DictTypeRequest request) {
        SysDictType entity = new SysDictType();
        apply(entity, request);
        entity.setDeleted(0);
        typeMapper.insert(entity);
        return typeMapper.selectById(entity.getId());
    }

    @Transactional(rollbackFor = Exception.class)
    public SysDictType updateType(Long id, DictTypeRequest request) {
        SysDictType entity = requireType(id);
        String oldType = entity.getDictType();
        apply(entity, request);
        if (!oldType.equals(entity.getDictType())) {
            itemMapper.renameType(oldType, entity.getDictType());
        }
        typeMapper.updateById(entity);
        return typeMapper.selectById(id);
    }

    @Transactional(rollbackFor = Exception.class)
    public void deleteType(Long id) {
        SysDictType type = requireType(id);
        typeMapper.logicDelete(id);
        itemMapper.logicDeleteByType(type.getDictType());
    }

    public SysDictItem createItem(DictItemRequest request) {
        requireEnabledType(request.dictType());
        SysDictItem entity = new SysDictItem();
        apply(entity, request);
        entity.setDeleted(0);
        itemMapper.insert(entity);
        return itemMapper.selectById(entity.getId());
    }

    public SysDictItem updateItem(Long id, DictItemRequest request) {
        requireEnabledType(request.dictType());
        SysDictItem entity = requireItem(id);
        apply(entity, request);
        itemMapper.updateById(entity);
        return itemMapper.selectById(id);
    }

    public void deleteItem(Long id) {
        requireItem(id);
        itemMapper.logicDelete(id);
    }

    private SysDictType requireEnabledType(String dictType) {
        SysDictType type = typeMapper.selectOne(Wrappers.<SysDictType>lambdaQuery()
                .eq(SysDictType::getDictType, dictType)
                .eq(SysDictType::getStatus, 1)
                .eq(SysDictType::getDeleted, 0)
                .last("LIMIT 1"));
        if (type == null) {
            throw new BizException(404, "字典类型不存在或已停用");
        }
        return type;
    }

    private SysDictType requireType(Long id) {
        SysDictType type = id == null ? null : typeMapper.selectById(id);
        if (type == null || Integer.valueOf(1).equals(type.getDeleted())) {
            throw new BizException(404, "字典类型不存在");
        }
        return type;
    }

    private SysDictItem requireItem(Long id) {
        SysDictItem item = id == null ? null : itemMapper.selectById(id);
        if (item == null || Integer.valueOf(1).equals(item.getDeleted())) {
            throw new BizException(404, "字典项不存在");
        }
        return item;
    }

    private static void apply(SysDictType entity, DictTypeRequest request) {
        entity.setDictType(request.dictType().trim());
        entity.setDictName(request.dictName().trim());
        entity.setStatus(normalizeFlag(request.status(), 1));
        entity.setRemark(blankToNull(request.remark()));
    }

    private static void apply(SysDictItem entity, DictItemRequest request) {
        entity.setDictType(request.dictType().trim());
        entity.setDictLabel(request.dictLabel().trim());
        entity.setDictValue(request.dictValue().trim());
        entity.setTagType(blankToNull(request.tagType()));
        entity.setSortNo(request.sortNo() == null ? 0 : request.sortNo());
        entity.setStatus(normalizeFlag(request.status(), 1));
        entity.setRemark(blankToNull(request.remark()));
    }

    private static int normalizeFlag(Integer value, int defaultValue) {
        if (value == null) {
            return defaultValue;
        }
        if (value != 0 && value != 1) {
            throw new BizException(ErrorCode.PARAM_INVALID, "状态值只能是 0 或 1");
        }
        return value;
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
