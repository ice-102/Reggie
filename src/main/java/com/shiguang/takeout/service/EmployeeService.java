package com.shiguang.takeout.service;

import com.shiguang.takeout.common.BusinessException;
import com.shiguang.takeout.common.JwtUtil;
import com.shiguang.takeout.dto.AdminLoginDTO;
import com.shiguang.takeout.dto.PasswordDTO;
import com.shiguang.takeout.entity.Employee;
import com.shiguang.takeout.mapper.EmployeeMapper;
import com.shiguang.takeout.vo.AdminLoginVO;
import lombok.RequiredArgsConstructor;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 管理端账号业务：登录、新增账号、改密码
 */
@Service
@RequiredArgsConstructor
public class EmployeeService {

    /** 新增账号时的默认密码 */
    private static final String DEFAULT_PASSWORD = "123456";

    // ================= 任务2：登录失败限制相关变量 =================
    // 记录失败次数
    private static final Map<String, Integer> FAIL_COUNT = new ConcurrentHashMap<>();
    // 记录锁定到期的时间戳
    private static final Map<String, Long> LOCK_TIME = new ConcurrentHashMap<>();

    private static final int MAX_FAIL = 5;
    private static final long LOCK_DURATION_MS = 5 * 60 * 1000; // 5分钟

    // ================= 任务3：密码复杂度正则 =================
    // 8-12位，必须包含大小写字母、数字、特殊字符(如 @ $ ! % * ? &)
    private static final String PASSWORD_REGEX = "^(?=.*[a-z])(?=.*[A-Z])(?=.*\\d)(?=.*[@$!%*?&])[A-Za-z\\d@$!%*?&]{8,12}$";

    private final EmployeeMapper employeeMapper;
    private final BCryptPasswordEncoder passwordEncoder;
    private final JwtUtil jwtUtil;

    /**
     * 登录：四道关卡，缺一不可
     * 加上任务2的锁定拦截
     */
    public AdminLoginVO login(AdminLoginDTO dto) {
        String username = dto.getUsername().trim();

        // ★ 任务2：检查是否被锁定
        Long lockExpire = LOCK_TIME.get(username);
        if (lockExpire != null && System.currentTimeMillis() < lockExpire) {
            throw new BusinessException("该账号已被锁定，请5分钟后再试");
        } else if (lockExpire != null) {
            // 锁定时间已过，清理状态
            LOCK_TIME.remove(username);
            FAIL_COUNT.remove(username);
        }

        // ① 查账号。trim() 去掉用户误输入的首尾空格
        Employee employee = employeeMapper.getByUsername(username);
        if (employee == null) {
            recordFail(username); // ★ 任务2：记录失败
            throw new BusinessException("账号或密码错误");
        }

        // ② 校验密码：不是解密比对，而是把明文再算一遍哈希，比较结果
        if (!passwordEncoder.matches(dto.getPassword(), employee.getPassword())) {
            recordFail(username); // ★ 任务2：记录失败
            throw new BusinessException("账号或密码错误");
        }

        // ③ 校验状态：密码对了，但账号可能已被管理员停用
        if (employee.getStatus() != null && employee.getStatus() == 0) {
            throw new BusinessException("该账号已被禁用，请联系管理员");
        }

        // ★ 任务2：登录成功，清空失败记录
        FAIL_COUNT.remove(username);
        LOCK_TIME.remove(username);

        // ④ 签发令牌。用管理端密钥签名，用户端接口验不过
        String token = jwtUtil.createAdminToken(employee.getId(), employee.getUsername(), employee.getName());
        return new AdminLoginVO(token, employee.getId(), employee.getUsername(), employee.getName(), employee.getRole());
    }

    /** 查当前登录人。返回前把密码哈希抹掉，避免跟着响应泄露出去 */
    public Employee getById(Long id) {
        Employee e = employeeMapper.getById(id);
        if (e != null) {
            e.setPassword(null);
        }
        return e;
    }


    /**
     * 新增账号（管理端的「注册」）
     */
    public void save(Employee employee) {
        if (!StringUtils.hasText(employee.getUsername())) {
            throw new BusinessException("请输入登录账号");
        }
        if (!StringUtils.hasText(employee.getName())) {
            throw new BusinessException("请输入姓名");
        }
        if (employeeMapper.countByUsername(employee.getUsername().trim(), null) > 0) {
            throw new BusinessException("账号已存在，请更换");
        }

        // 没填密码就用默认密码
        String raw = StringUtils.hasText(employee.getPassword()) ? employee.getPassword() : DEFAULT_PASSWORD;

        // ★ 任务3：如果前端传了密码，必须校验复杂度（如果是默认密码123456就不校验了，否则系统默认创建会报错）
        if (StringUtils.hasText(employee.getPassword()) && !raw.matches(PASSWORD_REGEX)) {
            throw new BusinessException("密码必须为8-12位，且包含大小写字母、数字和特殊字符");
        }

        employee.setUsername(employee.getUsername().trim());
        // ★ 核心：明文 → BCrypt 哈希。同一个密码每次 encode 结果都不同（因为盐随机）
        employee.setPassword(passwordEncoder.encode(raw));
        employee.setRole(StringUtils.hasText(employee.getRole()) ? employee.getRole() : "EMPLOYEE");
        employee.setStatus(employee.getStatus() == null ? 1 : employee.getStatus());

        employeeMapper.insert(employee);
    }

    /**
     * 修改密码
     */
    public void changePassword(Long id, PasswordDTO dto) {
        Employee employee = employeeMapper.getById(id);
        if (employee == null) {
            throw new BusinessException("账号不存在");
        }
        if (!passwordEncoder.matches(dto.getOldPassword(), employee.getPassword())) {
            throw new BusinessException("原密码不正确");
        }

        // ★ 任务3：替换原来的 长度 < 6 的校验，改为正则校验
        if (!dto.getNewPassword().matches(PASSWORD_REGEX)) {
            throw new BusinessException("新密码必须为8-12位，且包含大小写字母、数字和特殊字符");
        }

        Employee update = new Employee();
        update.setId(id);
        update.setPassword(passwordEncoder.encode(dto.getNewPassword()));
        employeeMapper.update(update);
    }

    // ★ 任务2：记录失败次数的私有方法
    private void recordFail(String username) {
        int count = FAIL_COUNT.getOrDefault(username, 0) + 1;
        FAIL_COUNT.put(username, count);

        if (count >= MAX_FAIL) {
            // 达到 5 次，锁定
            LOCK_TIME.put(username, System.currentTimeMillis() + LOCK_DURATION_MS);
            FAIL_COUNT.remove(username); // 清空计数
        }
    }

    /**
     * 条件查询员工列表，name、status 可选，覆盖四种组合
     */
    public List<Employee> list(String name, Integer status) {
        List<Employee> list = employeeMapper.list(name, status);
        // 统一把密码置空脱敏
        for (Employee emp : list) {
            emp.setPassword(null);
        }
        return list;
    }


}
