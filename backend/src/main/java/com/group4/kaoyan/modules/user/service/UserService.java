package com.group4.kaoyan.modules.user.service;

import cn.dev33.satoken.stp.StpUtil;
import cn.hutool.crypto.digest.BCrypt;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.group4.kaoyan.common.BizException;
import com.group4.kaoyan.modules.auth.service.SessionService;
import com.group4.kaoyan.modules.user.entity.SysUser;
import com.group4.kaoyan.modules.user.mapper.UserMapper;
import com.group4.kaoyan.platform.security.crypto.EmailBlindIndex;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;

/**
 * 用户资料：本人的昵称、邮箱、头像与密码维护。
 * 账号本身（登录名、角色、启停）由 auth / admin 模块负责。
 */
@Service
@RequiredArgsConstructor
public class UserService {

    private final UserMapper userMapper;
    private final SessionService sessionService;

    public SysUser profile() {
        SysUser user = userMapper.selectById(StpUtil.getLoginIdAsLong());
        if (user == null) {
            throw new BizException(404, "用户不存在");
        }
        return user;
    }

    public SysUser updateProfile(String nickname, String email, String avatar) {
        Long userId = StpUtil.getLoginIdAsLong();
        SysUser update = new SysUser();
        update.setId(userId);
        update.setNickname(nickname);
        // email 由 TypeHandler 加密入库；这里同步维护盲索引，否则改邮箱后
        // 邮箱登录/找回密码会查不到人（安全策略第 2 条）
        update.setEmail(email);
        update.setEmailHash(EmailBlindIndex.of(email));
        update.setAvatar(avatar);
        update.setUpdateTime(LocalDateTime.now());
        userMapper.updateById(update);
        return userMapper.selectById(userId);
    }

    public void changePassword(String oldPassword, String newPassword) {
        if (newPassword == null || newPassword.length() < 6) {
            throw new BizException("新密码至少 6 位");
        }
        SysUser user = profile();
        if (!BCrypt.checkpw(oldPassword, user.getPasswordHash())) {
            throw new BizException("原密码不正确");
        }
        SysUser update = new SysUser();
        update.setId(user.getId());
        update.setPasswordHash(BCrypt.hashpw(newPassword));
        update.setUpdateTime(LocalDateTime.now());
        userMapper.updateById(update);
        // 改密后吊销该账号全部会话，与「重置密码后旧 Token 全量失效」保持同一口径（P2 改造清单 C 项）
        sessionService.logoutUser(user.getId());
    }

    /** 供其他模块按登录名查用户，避免各处重复拼条件 */
    public SysUser findByUsername(String username) {
        return userMapper.selectOne(Wrappers.<SysUser>lambdaQuery().eq(SysUser::getUsername, username));
    }
}
