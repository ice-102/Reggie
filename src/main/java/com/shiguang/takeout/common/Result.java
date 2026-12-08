package com.shiguang.takeout.common;

import lombok.Data;
import java.io.Serializable;

/**
 * 统一响应结果
 *
 * 约定三个状态码：
 *   code = 200    登录成功
 *   code = 404    登录失败
 *   code = 500    未登录 / 登录已失效
 */
@Data
public class Result<T> implements Serializable {

    private Integer code;
    private String msg;
    private T data;

    // 登录成功
    public static <T> Result<T> success() {
        Result<T> r = new Result<>();
        r.code = 200;
        r.msg = "操作成功";
        return r;
    }

    public static <T> Result<T> success(T data) {
        Result<T> r = new Result<>();
        r.code = 200;
        r.msg = "操作成功";
        r.data = data;
        return r;
    }

    public static <T> Result<T> success(String msg, T data) {
        Result<T> r = new Result<>();
        r.code = 200;
        r.msg = msg;
        r.data = data;
        return r;
    }

    // 登录失败（404）
    public static <T> Result<T> errorLogin(String msg) {
        Result<T> r = new Result<>();
        r.code = 404;
        r.msg = msg;
        return r;
    }

    // 未登录（500）
    public static <T> Result<T> noLogin(String msg) {
        Result<T> r = new Result<>();
        r.code = 500;
        r.msg = msg;
        return r;
    }

    // 通用自定义 code
    public static <T> Result<T> error(Integer code, String msg) {
        Result<T> r = new Result<>();
        r.code = code;
        r.msg = msg;
        return r;
    }
}
