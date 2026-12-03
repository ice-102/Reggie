package com.shiguang.takeout.service;

import com.shiguang.takeout.common.BusinessException;
import com.shiguang.takeout.common.JwtUtil;
import com.shiguang.takeout.dto.UserLoginDTO;
import com.shiguang.takeout.entity.User;
import com.shiguang.takeout.mapper.UserMapper;
import com.shiguang.takeout.vo.UserLoginVO;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.util.Map;
import java.util.Random;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 用户端登录：手机号 + 短信验证码
 *
 * 这个类是全篇最值得看的一段代码：注册和登录被合并成了同一个方法。
 *
 * 为什么可以合并？
 *   手机号 + 验证码的方式里，「能不能证明这个手机号是你的」这一步，
 *   登录和注册是完全一样的。既然已经验证过了，就没必要再让用户填一次表单。
 *
 * 流程：
 *   验证码对不对 → 按手机号查人 → 查不到就插入 → 签发令牌
 */
@Service
@RequiredArgsConstructor
public class UserAuthService {

    private final UserMapper userMapper;
    private final JwtUtil jwtUtil;

    /** 演示环境固定验证码，来自 application.yml 的 takeout.demo-sms-code */
    @Value("${takeout.demo-sms-code}")
    private String demoCode;

    // ★ 任务1：用来临时存储手机号和随机验证码的对应关系
    private static final Map<String, String> CODE_CACHE = new ConcurrentHashMap<>();

    /**
     * 发送验证码
     *
     * 真实项目这里应该：
     *   1. 生成 6 位随机数
     *   2. 调用短信服务商接口发出去
     *   3. 存进 Redis，设 5 分钟过期
     *   4. 做频率限制（同一手机号 60 秒一次、一天 10 次）
     *
     * 演示环境为了让学生能直接跑通，固定返回 123456，并直接告诉前端。
     * ★ 上线前必须改掉，否则任何人都能登录任意手机号。
     */
    public String sendCode(String phone) {
        if (phone == null || !phone.matches("^1[3-9]\\d{9}$")) {
            throw new BusinessException("手机号格式不正确");
        }

        // ★ 任务1：生成 6 位随机验证码
        String randomCode = String.format("%06d", new Random().nextInt(1000000));

        // 存入缓存
        CODE_CACHE.put(phone, randomCode);

        // 模拟发送短信：打印到控制台
        System.out.println("================ 模拟短信 ================");
        System.out.println("手机号: " + phone + " 的验证码是: " + randomCode);
        System.out.println("==========================================");

        // 不再把验证码返回给前端
        return "验证码已发送";
    }

    /**
     * 登录 / 注册
     */
    public UserLoginVO login(UserLoginDTO dto) {
        // ① 校验验证码
        // ★ 任务1：从缓存中获取验证码进行比对
        String cachedCode = CODE_CACHE.get(dto.getPhone());
        if (cachedCode == null || !cachedCode.equals(dto.getCode())) {
            throw new BusinessException("验证码不正确");
        }
        // 验证通过后，移除缓存中的验证码，防止被重复使用
        CODE_CACHE.remove(dto.getPhone());

        // ② 按手机号查人
        User user = userMapper.getByPhone(dto.getPhone());
        boolean isNew = false;

        // ③ 查不到 —— 这就是新用户，就地完成注册
        if (user == null) {
            user = new User();
            user.setPhone(dto.getPhone());
            // 昵称自动生成：食光用户 + 手机后四位，例如「食光用户1111」
            user.setName("食光用户" + dto.getPhone().substring(7));
            userMapper.insert(user);
            isNew = true;
        }

        // ④ 签发用户端令牌（用 user-secret，管理端接口验不过）
        String token = jwtUtil.createUserToken(user.getId());
        return new UserLoginVO(token, user.getId(), user.getPhone(), user.getName(), isNew);
    }

    public User getById(Long id) {
        return userMapper.getById(id);
    }
}