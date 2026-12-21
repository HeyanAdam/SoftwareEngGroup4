package com.group4.kaoyan.modules.auth.service;

import cn.dev33.satoken.SaManager;
import cn.dev33.satoken.stp.SaLoginModel;
import cn.dev33.satoken.stp.StpUtil;
import cn.hutool.crypto.digest.BCrypt;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.group4.kaoyan.common.security.RbacSnapshotCache;
import com.group4.kaoyan.common.security.RoleConstants;
import com.group4.kaoyan.common.util.LogSafe;
import com.group4.kaoyan.modules.auth.dto.LoginRequest;
import com.group4.kaoyan.modules.auth.dto.PasswordResetRequest;
import com.group4.kaoyan.modules.auth.dto.RegisterRequest;
import com.group4.kaoyan.modules.auth.entity.SysRole;
import com.group4.kaoyan.modules.audit.service.LoginLogService;
import com.group4.kaoyan.modules.auth.mapper.RoleMapper;
import com.group4.kaoyan.modules.auth.service.AuthIdempotencyService.Guard;
import com.group4.kaoyan.modules.auth.support.AuthException;
import com.group4.kaoyan.modules.auth.support.AuthTexts;
import com.group4.kaoyan.modules.auth.support.ClientRequest;
import com.group4.kaoyan.modules.auth.support.EmailCodePurpose;
import com.group4.kaoyan.modules.auth.support.EmailMasker;
import com.group4.kaoyan.modules.auth.support.JwtTokenService;
import com.group4.kaoyan.modules.auth.support.LoginType;
import com.group4.kaoyan.modules.auth.support.PasswordPolicy;
import com.group4.kaoyan.modules.auth.vo.CurrentUserVO;
import com.group4.kaoyan.modules.auth.vo.LoginVO;
import com.group4.kaoyan.modules.auth.vo.RegisterVO;
import com.group4.kaoyan.modules.system.service.MenuService;
import com.group4.kaoyan.modules.user.entity.SysUser;
import com.group4.kaoyan.modules.user.mapper.UserMapper;
import com.group4.kaoyan.modules.user.mapper.UserProfileMapper;
import com.group4.kaoyan.platform.security.crypto.EmailBlindIndex;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Locale;

/**
 * 认证核心服务：账号密码登录、邮箱验证码登录、注册、重置密码、当前用户、退出登录。
 *
 * <p>登录失败一律返回 10002「账号或密码错误」，不区分账号不存在与密码错误；
 * 账号锁定返回 423 + 10003；验证码相关返回 10005。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AuthService {

    /** 匿名接口（注册、重置密码）在幂等表里用 0 占位 user_id */
    private static final long ANONYMOUS_USER_ID = 0L;
    private static final String ENDPOINT_REGISTER = "/api/v1/auth/register";
    private static final String ENDPOINT_PASSWORD_RESET = "/api/v1/auth/password-reset";

    private final UserMapper userMapper;
    private final RoleMapper roleMapper;
    private final UserProfileMapper userProfileMapper;
    private final CaptchaService captchaService;
    private final EmailCodeService emailCodeService;
    private final LoginAttemptService loginAttemptService;
    private final SessionService sessionService;
    private final LoginLogService loginLogService;
    private final AuthIdempotencyService AuthIdempotencyService;
    /** 权限快照缓存：与 StpInterfaceImpl 共用，保证「登录返回的角色权限」和「注解鉴权」口径一致 */
    private final RbacSnapshotCache rbacSnapshotCache;
    /** JWT 签发：登录会话之上生成自包含 HS256 三段式令牌 */
    private final JwtTokenService jwtTokenService;
    /** 后台准入口径：与菜单过滤共用 MenuService.hasAdminConsoleAccess，避免前后端各猜一套 */
    private final MenuService menuService;
    private final TransactionTemplate transactionTemplate;

    // ==================== 登录 ====================

    public LoginVO login(LoginRequest request, ClientRequest client) {
        LoginType loginType = LoginType.parse(request.getLoginType());
        return switch (loginType) {
            case PASSWORD -> loginByPassword(request, client);
            case EMAIL_CODE -> loginByEmailCode(request, client);
        };
    }

    private LoginVO loginByPassword(LoginRequest request, ClientRequest client) {
        String account = AuthTexts.requireText(request.getAccount(), "账号不能为空");
        String password = AuthTexts.requireText(request.getPassword(), "密码不能为空");

        long lockedSeconds = loginAttemptService.lockedSeconds(account);
        if (lockedSeconds > 0) {
            loginLogService.record(null, account, false, "账号锁定中");
            throw AuthException.locked(lockedSeconds);
        }

        // 校验图形验证码（一次性，输错计数在 CaptchaService 内处理）
        captchaService.verify(request.getCaptchaKey(), request.getCaptchaCode());

        SysUser user = findByAccount(account);
        if (user == null) {
            loginAttemptService.onFailure(account, client.ipKey());
            loginLogService.record(null, account, false, "账号不存在");
            log.info("登录失败：账号不存在, account={}, ip={}", LogSafe.of(account), LogSafe.of(client.ip()));
            throw AuthException.badCredentials();
        }
        if (isDisabled(user)) {
            loginLogService.record(user.getId(), account, false, "账号已禁用");
            throw AuthException.disabled();
        }
        if (!BCrypt.checkpw(password, user.getPasswordHash())) {
            int failures = loginAttemptService.onFailure(account, client.ipKey());
            loginLogService.record(user.getId(), account, false, "密码错误");
            log.info("登录失败：密码错误, account={}, ip={}, failures={}", LogSafe.of(account), LogSafe.of(client.ip()), failures);
            throw AuthException.badCredentials();
        }

        loginAttemptService.onSuccess(account, client.ipKey());
        return issueToken(user, client);
    }

    private LoginVO loginByEmailCode(LoginRequest request, ClientRequest client) {
        String email = AuthTexts.normalizeEmail(request.getEmail());
        String verifyCode = AuthTexts.requireText(request.getVerifyCode(), "验证码不能为空");

        emailCodeService.consume(email, EmailCodePurpose.EMAIL_LOGIN, verifyCode);

        SysUser user = findByEmail(email);
        if (user == null) {
            loginLogService.record(null, email, false, "邮箱未注册");
            throw AuthException.userNotFound("用户不存在");
        }
        if (isDisabled(user)) {
            loginLogService.record(user.getId(), email, false, "账号已禁用");
            throw AuthException.disabled();
        }
        return issueToken(user, client);
    }

    /** 登录成功：签发 JWT（HS256 三段式），返回角色与权限快照，并写入登录日志。 */
    private LoginVO issueToken(SysUser user, ClientRequest client) {
        RbacSnapshotCache.Snapshot snapshot = rbacSnapshotCache.get(user.getId());
        String jwt = jwtTokenService.issue(user.getId(), user.getUsername(),
                snapshot.roles(), snapshot.permissions());

        // JWT 同时作为 Sa-Token 登录令牌值：会话映射仍落 Redis，鉴权链不变
        StpUtil.login(user.getId(), SaLoginModel.create().setToken(jwt));

        LoginVO vo = new LoginVO();
        vo.setToken(jwt);
        vo.setTokenType("Bearer");
        vo.setExpiresIn(SaManager.getConfig().getTimeout());
        vo.setUserId(user.getId());
        vo.setUsername(user.getUsername());
        vo.setNickname(user.getNickname());
        vo.setRoles(snapshot.roles());
        vo.setPermissions(snapshot.permissions());
        vo.setAdminAccess(menuService.hasAdminConsoleAccess(snapshot.permissions()));
        vo.setHasProfile(userProfileMapper.countByUserId(user.getId()) > 0);

        loginLogService.record(user.getId(), user.getUsername(), true, null);
        log.info("登录成功: userId={}, account={}, ip={}", user.getId(), LogSafe.of(user.getUsername()), LogSafe.of(client.ip()));
        return vo;
    }

    // ==================== 注册 ====================

    public RegisterVO register(RegisterRequest request, String idempotencyKey, ClientRequest client) {
        if (!Boolean.TRUE.equals(request.getAgreeAgreement())) {
            throw AuthException.paramInvalid("请先阅读并同意用户协议");
        }
        String username = AuthTexts.normalizeUsername(request.getUsername());
        String email = AuthTexts.normalizeEmail(request.getEmail());
        PasswordPolicy.validateMatch(request.getPassword(), request.getConfirmPassword());
        String verifyCode = AuthTexts.requireText(request.getVerifyCode(), "验证码不能为空");

        Guard guard = AuthIdempotencyService.begin(ANONYMOUS_USER_ID, ENDPOINT_REGISTER, idempotencyKey,
                AuthIdempotencyService.requestHash(username, email, verifyCode));
        if (guard.hasCache()) {
            return AuthIdempotencyService.readCache(guard, RegisterVO.class);
        }

        try {
            RegisterVO vo = transactionTemplate.execute(status ->
                    createAccount(username, email, verifyCode, request));
            AuthIdempotencyService.success(guard, 0, vo);
            return vo;
        } catch (RuntimeException e) {
            AuthIdempotencyService.failure(guard);
            throw e;
        }
    }

    /** 注册事务体：查重 → 消费验证码 → 落库 → 绑定 STUDENT → 建立登录态。 */
    private RegisterVO createAccount(String username, String email, String verifyCode, RegisterRequest request) {
        if (countByUsername(username) > 0) {
            throw AuthException.accountExists("账号已存在");
        }
        if (countByEmail(email) > 0) {
            throw AuthException.accountExists("邮箱已被注册");
        }
        emailCodeService.consume(email, EmailCodePurpose.REGISTER, verifyCode);

        SysUser user = new SysUser();
        user.setUsername(username);
        user.setEmail(email);
        // 邮箱以密文入库，查询走 email_hash 盲索引（安全策略第 2 条）
        user.setEmailHash(EmailBlindIndex.of(email));
        user.setPasswordHash(BCrypt.hashpw(request.getPassword()));
        user.setNickname(AuthTexts.normalizeNickname(request.getNickname(), username));
        user.setStatus(1);
        user.setCreateTime(LocalDateTime.now());
        user.setUpdateTime(LocalDateTime.now());
        try {
            userMapper.insert(user);
        } catch (DuplicateKeyException e) {
            throw AuthException.accountExists("账号已存在");
        }

        // 接口文档 3.2：注册不得自动把第一个注册用户设为管理员，一律绑定 STUDENT
        SysRole studentRole = findRole(RoleConstants.STUDENT);
        if (studentRole == null) {
            log.warn("注册时未找到 STUDENT 角色，用户 {} 尚未绑定角色，请检查 RbacInitializer", LogSafe.of(username));
        } else {
            roleMapper.bindUserRole(user.getId(), studentRole.getId());
            // 新用户刚落库，清掉可能存在的空快照，避免首次鉴权拿着空权限
            rbacSnapshotCache.evict(user.getId());
        }

        RbacSnapshotCache.Snapshot snapshot = rbacSnapshotCache.get(user.getId());
        String jwt = jwtTokenService.issue(user.getId(), user.getUsername(),
                snapshot.roles(), snapshot.permissions());
        StpUtil.login(user.getId(), SaLoginModel.create().setToken(jwt));
        RegisterVO vo = new RegisterVO();
        vo.setUserId(user.getId());
        vo.setUsername(user.getUsername());
        vo.setNickname(user.getNickname());
        vo.setToken(jwt);
        vo.setTokenType("Bearer");
        log.info("注册成功: userId={}, username={}", user.getId(), LogSafe.of(username));
        return vo;
    }

    // ==================== 重置密码 ====================

    public void resetPassword(PasswordResetRequest request, String idempotencyKey, ClientRequest client) {
        String email = AuthTexts.normalizeEmail(request.getEmail());
        PasswordPolicy.validateMatch(request.getNewPassword(), request.getConfirmPassword());
        String verifyCode = AuthTexts.requireText(request.getVerifyCode(), "验证码不能为空");

        Guard guard = AuthIdempotencyService.begin(ANONYMOUS_USER_ID, ENDPOINT_PASSWORD_RESET, idempotencyKey,
                AuthIdempotencyService.requestHash(email, verifyCode));
        if (guard.hasCache()) {
            return;
        }

        try {
            Long userId = transactionTemplate.execute(status -> {
                emailCodeService.consume(email, EmailCodePurpose.RESET_PASSWORD, verifyCode);
                SysUser user = findByEmail(email);
                if (user == null) {
                    throw AuthException.userNotFound("用户不存在");
                }
                user.setPasswordHash(BCrypt.hashpw(request.getNewPassword()));
                user.setUpdateTime(LocalDateTime.now());
                userMapper.updateById(user);
                return user.getId();
            });

            // 密码变了，旧登录态必须全部失效（接口文档 3.6）
            if (userId != null) {
                sessionService.logoutUser(userId);
                loginLogService.record(userId, email, true, "重置密码");
            }
            AuthIdempotencyService.success(guard, 0, Boolean.TRUE);
        } catch (RuntimeException e) {
            AuthIdempotencyService.failure(guard);
            throw e;
        }
    }

    // ==================== 当前用户 / 退出 ====================

    public CurrentUserVO currentUser() {
        Long userId = StpUtil.getLoginIdAsLong();
        SysUser user = userMapper.selectById(userId);
        if (user == null) {
            throw AuthException.userNotFound("用户不存在");
        }
        CurrentUserVO vo = new CurrentUserVO();
        vo.setUserId(user.getId());
        vo.setUsername(user.getUsername());
        vo.setNickname(user.getNickname());
        vo.setEmailMasked(EmailMasker.mask(user.getEmail()));
        RbacSnapshotCache.Snapshot snapshot = rbacSnapshotCache.get(userId);
        vo.setRoles(snapshot.roles());
        vo.setPermissions(snapshot.permissions());
        vo.setAdminAccess(menuService.hasAdminConsoleAccess(snapshot.permissions()));
        vo.setHasProfile(userProfileMapper.countByUserId(userId) > 0);
        return vo;
    }

    public void logout() {
        sessionService.logoutCurrentSession();
    }

    // ==================== 查询辅助 ====================

    private SysUser findByAccount(String account) {
        SysUser byUsername = userMapper.selectOne(Wrappers.<SysUser>lambdaQuery()
                .eq(SysUser::getUsername, account)
                .last("LIMIT 1"));
        if (byUsername != null) {
            return byUsername;
        }
        return findByEmail(account.toLowerCase(Locale.ROOT));
    }

    /**
     * 按邮箱查用户。
     *
     * <p>email 列现在是 AES-GCM 密文（IV 随机，同值不同密文），不能再
     * {@code LOWER(email) = ?}；改用 email_hash 盲索引等值匹配。</p>
     */
    private SysUser findByEmail(String email) {
        String hash = EmailBlindIndex.of(email);
        if (hash == null) {
            return null;
        }
        return userMapper.selectOne(Wrappers.<SysUser>lambdaQuery()
                .eq(SysUser::getEmailHash, hash)
                .last("LIMIT 1"));
    }

    private long countByUsername(String username) {
        return userMapper.selectCount(Wrappers.<SysUser>lambdaQuery().eq(SysUser::getUsername, username));
    }

    /** 注册查重：同样走 email_hash，保持与 findByEmail 一致的查询口径。 */
    private long countByEmail(String email) {
        String hash = EmailBlindIndex.of(email);
        if (hash == null) {
            return 0;
        }
        return userMapper.selectCount(Wrappers.<SysUser>lambdaQuery().eq(SysUser::getEmailHash, hash));
    }

    private SysRole findRole(String roleCode) {
        return roleMapper.selectOne(Wrappers.<SysRole>lambdaQuery().eq(SysRole::getRoleCode, roleCode));
    }

    private boolean isDisabled(SysUser user) {
        return user.getStatus() != null && user.getStatus() == 0;
    }

    /** 供 P2/P3 复用的权限快照查询：与 StpInterfaceImpl 走同一份缓存。 */
    public List<String> permissionsOf(Long userId) {
        return rbacSnapshotCache.get(userId).permissions();
    }

    public List<String> rolesOf(Long userId) {
        return rbacSnapshotCache.get(userId).roles();
    }
}

