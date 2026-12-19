package com.group4.kaoyan.modules.system.service;

import cn.dev33.satoken.stp.StpUtil;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.group4.kaoyan.common.BizException;
import com.group4.kaoyan.common.ErrorCode;
import com.group4.kaoyan.modules.system.dto.MenuRequest;
import com.group4.kaoyan.modules.system.dto.MenuVO;
import com.group4.kaoyan.modules.system.entity.SysMenu;
import com.group4.kaoyan.modules.system.mapper.SysMenuMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

@Service
@RequiredArgsConstructor
public class MenuService {

    private static final Set<String> SCOPES = Set.of("USER", "ADMIN");
    private static final Set<String> MENU_TYPES = Set.of("MENU", "GROUP");
    private static final Set<String> PROTECTED_KEYS = Set.of("admin-menus", "admin-dictionaries");

    private final SysMenuMapper menuMapper;

    /** 当前登录用户可见菜单：数据库决定树和路由，权限快照只负责过滤。 */
    public List<MenuVO> myMenus(String rawScope) {
        String scope = normalize(rawScope == null ? "USER" : rawScope, "范围");
        if (!SCOPES.contains(scope)) {
            throw new BizException(ErrorCode.PARAM_INVALID, "菜单范围只能是 USER 或 ADMIN");
        }
        Set<String> permissions = Set.copyOf(StpUtil.getPermissionList());
        List<SysMenu> rows = menuMapper.selectList(Wrappers.<SysMenu>lambdaQuery()
                .eq(SysMenu::getScope, scope)
                .eq(SysMenu::getVisible, 1)
                .eq(SysMenu::getStatus, 1)
                .eq(SysMenu::getDeleted, 0)
                .orderByAsc(SysMenu::getSortNo)
                .orderByAsc(SysMenu::getId));
        return buildTree(rows.stream().filter(menu -> allowed(menu, permissions)).toList());
    }

    public List<SysMenu> listAll(String rawScope) {
        var query = Wrappers.<SysMenu>lambdaQuery()
                .eq(SysMenu::getDeleted, 0)
                .orderByAsc(SysMenu::getScope)
                .orderByAsc(SysMenu::getSortNo)
                .orderByAsc(SysMenu::getId);
        if (rawScope != null && !rawScope.isBlank()) {
            query.eq(SysMenu::getScope, normalize(rawScope, "范围"));
        }
        return menuMapper.selectList(query);
    }

    public SysMenu create(MenuRequest request) {
        validate(request);
        SysMenu menu = new SysMenu();
        apply(menu, request);
        menu.setDeleted(0);
        menuMapper.insert(menu);
        return menuMapper.selectById(menu.getId());
    }

    public SysMenu update(Long id, MenuRequest request) {
        validate(request);
        SysMenu menu = requireMenu(id);
        if (PROTECTED_KEYS.contains(menu.getMenuKey())) {
            throw new BizException(ErrorCode.DATA_CONFLICT, "系统管理菜单不可修改");
        }
        if (id.equals(request.parentId())) {
            throw new BizException(ErrorCode.PARAM_INVALID, "菜单不能把自己设为父节点");
        }
        apply(menu, request);
        menuMapper.updateById(menu);
        return menuMapper.selectById(id);
    }

    public void delete(Long id) {
        SysMenu menu = requireMenu(id);
        if (PROTECTED_KEYS.contains(menu.getMenuKey())) {
            throw new BizException(ErrorCode.DATA_CONFLICT, "系统管理菜单不可删除");
        }
        Long children = menuMapper.selectCount(Wrappers.<SysMenu>lambdaQuery()
                .eq(SysMenu::getParentId, id)
                .eq(SysMenu::getDeleted, 0));
        if (children != null && children > 0) {
            throw new BizException(ErrorCode.DATA_CONFLICT, "请先删除该菜单的子节点");
        }
        menuMapper.logicDelete(id);
    }

    private SysMenu requireMenu(Long id) {
        SysMenu menu = id == null ? null : menuMapper.selectById(id);
        if (menu == null || Integer.valueOf(1).equals(menu.getDeleted())) {
            throw new BizException(404, "菜单不存在");
        }
        return menu;
    }

    private void validate(MenuRequest request) {
        String scope = normalize(request.scope(), "范围");
        if (!SCOPES.contains(scope)) {
            throw new BizException(ErrorCode.PARAM_INVALID, "菜单范围只能是 USER 或 ADMIN");
        }
        String type = normalize(request.menuType(), "菜单类型");
        if (!MENU_TYPES.contains(type)) {
            throw new BizException(ErrorCode.PARAM_INVALID, "菜单类型只能是 MENU 或 GROUP");
        }
        if ("MENU".equals(type)) {
            if (request.path() == null || request.path().isBlank()
                    || request.component() == null || request.component().isBlank()) {
                throw new BizException(ErrorCode.PARAM_INVALID, "菜单节点必须填写路由路径和组件标识");
            }
        }
        if (request.parentId() != null) {
            SysMenu parent = requireMenu(request.parentId());
            if (!scope.equals(normalize(parent.getScope(), "父菜单范围"))) {
                throw new BizException(ErrorCode.PARAM_INVALID, "父子菜单必须属于同一范围");
            }
        }
    }

    private void apply(SysMenu menu, MenuRequest request) {
        menu.setParentId(request.parentId());
        menu.setMenuKey(normalize(request.menuKey(), "菜单标识"));
        menu.setTitle(request.title().trim());
        menu.setPath(blankToNull(request.path()));
        menu.setComponent(blankToNull(request.component()));
        menu.setIcon(blankToNull(request.icon()));
        menu.setMenuType(normalize(request.menuType(), "菜单类型"));
        menu.setPermissionCodes(normalizePermissions(request.permissionCodes()));
        menu.setScope(normalize(request.scope(), "范围"));
        menu.setSortNo(request.sortNo() == null ? 0 : request.sortNo());
        menu.setVisible(request.visible() == null ? 1 : flag(request.visible()));
        menu.setStatus(request.status() == null ? 1 : flag(request.status()));
    }

    private List<MenuVO> buildTree(List<SysMenu> rows) {
        Map<Long, MenuVO> nodes = new LinkedHashMap<>();
        for (SysMenu row : rows) {
            nodes.put(row.getId(), MenuVO.from(row));
        }
        List<MenuVO> roots = new ArrayList<>();
        for (MenuVO node : nodes.values()) {
            MenuVO parent = node.parentId() == null ? null : nodes.get(node.parentId());
            if (parent == null) {
                roots.add(prune(node, nodes));
            }
        }
        return roots;
    }

    private MenuVO prune(MenuVO node, Map<Long, MenuVO> nodes) {
        List<MenuVO> children = nodes.values().stream()
                .filter(candidate -> node.id().equals(candidate.parentId()))
                .map(candidate -> prune(candidate, nodes))
                .filter(candidate -> !"GROUP".equals(candidate.menuType()) || !candidate.children().isEmpty())
                .toList();
        return node.withChildren(children);
    }

    private static boolean allowed(SysMenu menu, Set<String> permissions) {
        String raw = menu.getPermissionCodes();
        if (raw == null || raw.isBlank()) {
            return true;
        }
        return Arrays.stream(raw.split(","))
                .map(String::trim)
                .filter(code -> !code.isEmpty())
                .anyMatch(permissions::contains);
    }

    private static String normalizePermissions(String raw) {
        if (raw == null || raw.isBlank()) {
            return "";
        }
        return Arrays.stream(raw.split(","))
                .map(String::trim)
                .filter(code -> !code.isEmpty())
                .distinct()
                .reduce((left, right) -> left + "," + right)
                .orElse("");
    }

    private static String normalize(String value, String label) {
        if (value == null || value.isBlank()) {
            throw new BizException(ErrorCode.PARAM_INVALID, label + "不能为空");
        }
        return value.trim().toUpperCase(Locale.ROOT);
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    private static int flag(Integer value) {
        if (value == null || value == 0) {
            return 0;
        }
        if (value == 1) {
            return 1;
        }
        throw new BizException(ErrorCode.PARAM_INVALID, "状态值只能是 0 或 1");
    }
}
