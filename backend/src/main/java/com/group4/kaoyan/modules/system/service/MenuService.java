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

    /**
     * 后台入口哨兵权限码。
     *
     * <p>菜单的 {@code permission_codes} 里写 {@code admin:*} 表示「只要具备任意后台能力就可见」，
     * 由 {@link #hasAdminConsoleAccess(java.util.Collection)} 统一解释，避免把后台入口写死成
     * {@code admin:user:list,admin:role:list}——那种写法会让只被授予 {@code kb:view}
     * 这类非 admin 前缀能力的角色永远看不到后台入口。</p>
     */
    public static final String ADMIN_CONSOLE_SENTINEL = "admin:*";

    private final SysMenuMapper menuMapper;

    /** 当前登录用户可见菜单：数据库决定树和路由，权限快照只负责过滤。 */
    public List<MenuVO> myMenus(String rawScope) {
        String scope = normalize(rawScope == null ? "USER" : rawScope, "范围");
        if (!SCOPES.contains(scope)) {
            throw new BizException(ErrorCode.PARAM_INVALID, "菜单范围只能是 USER 或 ADMIN");
        }
        Set<String> permissions = Set.copyOf(StpUtil.getPermissionList());
        boolean consoleAccess = hasAdminConsoleAccess(permissions);
        List<SysMenu> rows = menuMapper.selectList(Wrappers.<SysMenu>lambdaQuery()
                .eq(SysMenu::getScope, scope)
                .eq(SysMenu::getVisible, 1)
                .eq(SysMenu::getStatus, 1)
                .eq(SysMenu::getDeleted, 0)
                .orderByAsc(SysMenu::getSortNo)
                .orderByAsc(SysMenu::getId));
        return buildTree(rows.stream().filter(menu -> allowed(menu, permissions, consoleAccess)).toList());
    }

    /**
     * 后台控制台准入判定：能否进入 /admin 域。
     *
     * <p>口径（任一命中即可）：</p>
     * <ol>
     *   <li>持有任意 {@code admin:*} 权限码（后台管理域的三段式权限）；</li>
     *   <li>持有任意一条「ADMIN 范围菜单」所要求的权限码，例如 {@code kb:view}（知识库）、
     *       {@code notice:publish}（通知发布）、{@code school:manage}。</li>
     * </ol>
     *
     * <p>这样后台能力不再和「角色名」或「admin: 前缀」绑定：给普通角色补一条知识库权限，
     * 该角色的用户就能进后台并只看到知识库页面，其余菜单仍由各自权限码过滤。</p>
     */
    public boolean hasAdminConsoleAccess(java.util.Collection<String> permissions) {
        if (permissions == null || permissions.isEmpty()) {
            return false;
        }
        if (permissions.stream().anyMatch(code -> code != null && code.startsWith("admin:"))) {
            return true;
        }
        Set<String> consoleCodes = adminScopePermissionCodes();
        return permissions.stream().anyMatch(consoleCodes::contains);
    }

    /** ADMIN 范围菜单声明过的权限码（不含哨兵），后台入口与准入判定共用这一份口径。 */
    private Set<String> adminScopePermissionCodes() {
        List<SysMenu> rows = menuMapper.selectList(Wrappers.<SysMenu>lambdaQuery()
                .eq(SysMenu::getScope, "ADMIN")
                .eq(SysMenu::getVisible, 1)
                .eq(SysMenu::getStatus, 1)
                .eq(SysMenu::getDeleted, 0));
        Set<String> codes = new java.util.HashSet<>();
        for (SysMenu row : rows) {
            for (String code : splitCodes(row.getPermissionCodes())) {
                if (!ADMIN_CONSOLE_SENTINEL.equals(code)) {
                    codes.add(code);
                }
            }
        }
        return codes;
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

    private static boolean allowed(SysMenu menu, Set<String> permissions, boolean consoleAccess) {
        String raw = menu.getPermissionCodes();
        if (raw == null || raw.isBlank()) {
            return true;
        }
        return splitCodes(raw).stream()
                .anyMatch(code -> ADMIN_CONSOLE_SENTINEL.equals(code)
                        ? consoleAccess
                        : permissions.contains(code));
    }

    /** 逗号分隔的权限码拆成集合（去空白、去空串）。 */
    private static Set<String> splitCodes(String raw) {
        if (raw == null || raw.isBlank()) {
            return Set.of();
        }
        return Arrays.stream(raw.split(","))
                .map(String::trim)
                .filter(code -> !code.isEmpty())
                .collect(java.util.stream.Collectors.toCollection(java.util.LinkedHashSet::new));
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
