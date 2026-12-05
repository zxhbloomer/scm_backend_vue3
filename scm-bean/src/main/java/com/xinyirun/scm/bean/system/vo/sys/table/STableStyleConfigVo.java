package com.xinyirun.scm.bean.system.vo.sys.table;

import com.fasterxml.jackson.annotation.JsonInclude;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;
import lombok.experimental.Accessors;

import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 表格外观与分页配置的入参与出参。
 *
 * <p>查询与保存共用一个结构：保存时前端只提交 page_code 与 style_json，其余字段由服务端补；
 * 查询时只回 id、page_code、staff_id、style_json、preset_json、u_time 与 dbversion，创建信息不出参。
 * 空字段不进 JSON，避免其它接口带出一堆 null。
 */
@Data
@Accessors(chain = true)
@JsonInclude(JsonInclude.Include.NON_NULL)
public class STableStyleConfigVo implements Serializable {

    private static final long serialVersionUID = 202612030002L;

    /**
     * 主键；覆盖保存时由服务端按 page_code 与 staff_id 查出，前端不需要回传
     */
    private Integer id;

    /**
     * 页面标识，取自路由 meta.page_code；长度与建表脚本的 varchar(64) 一致
     */
    @NotBlank(message = "页面标识不能为空，请刷新页面后重试")
    @Size(max = 64, message = "页面标识过长")
    private String page_code;

    /**
     * 归属人，由服务端按当前登录人写入，前端传了也不采信
     */
    private Long staff_id;

    /**
     * 外观与分页配置 JSON 原文；体积上限 16KB，颜色与档位数量再多也远用不到这个量
     */
    @NotBlank(message = "表格外观配置不能为空")
    @Size(max = 16384, message = "表格外观配置过大，请减少自定义颜色数量后重试")
    private String style_json;

    /**
     * 预设方案 JSON，查询出参用；写入走 STableStylePresetVo
     */
    private String preset_json;

    /**
     * 最后更新时间，前端据此判断本地缓存是否过期
     */
    private LocalDateTime u_time;

    /**
     * 版本号，仅回显；服务端保存时固定写 1，不参与并发判断
     */
    private Integer dbversion;
}
