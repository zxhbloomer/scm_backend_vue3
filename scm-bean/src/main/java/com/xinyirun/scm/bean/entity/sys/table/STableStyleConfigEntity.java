package com.xinyirun.scm.bean.entity.sys.table;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.experimental.Accessors;

import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 表格外观与分页配置。
 *
 * <p>一行是「一个页面 × 一个登录人」的一整套外观选择：表头底色与字重、斑马纹、悬浮色、
 * 边框模式、行高、磨玻璃、固定列阴影以及分页条数与档位，全部装在 style_json 里。
 * 字段与 s_table_style_config 的十列逐字对应，不为显示另加字段；需要面向前端拼装的出参由 VO 承担。
 */
@Data
@EqualsAndHashCode(callSuper = false)
@Accessors(chain = true)
@TableName("s_table_style_config")
public class STableStyleConfigEntity implements Serializable {

    private static final long serialVersionUID = 202612030001L;

    /**
     * 主键；与既有列配置表 s_table_column_config 同为整型自增
     */
    @TableId(value = "id", type = IdType.AUTO)
    private Integer id;

    /**
     * 页面标识，取自路由 meta.page_code；同一页面下的多个表格共用一套外观
     */
    @TableField("page_code")
    private String page_code;

    /**
     * 归属人，记当前登录员工的 staff_id；外观按人隔离，别人改不到我的配色
     */
    @TableField("staff_id")
    private Long staff_id;

    /**
     * 外观与分页配置 JSON 原文，由前端整体提交、整体读回，服务端只校验结构是否成立
     */
    @TableField("style_json")
    private String style_json;

    /**
     * 预设方案 JSON，结构与 style_json 同源，长度可达 256KB
     */
    @TableField("preset_json")
    private String preset_json;

    /**
     * 创建时间；覆盖保存时保留原值
     */
    @TableField("c_time")
    private LocalDateTime c_time;

    /**
     * 创建人；覆盖保存时保留原值
     */
    @TableField("c_id")
    private Long c_id;

    /**
     * 更新时间；新增与覆盖都写当前时间
     */
    @TableField("u_time")
    private LocalDateTime u_time;

    /**
     * 更新人
     */
    @TableField("u_id")
    private Long u_id;

    /**
     * 版本号列，仅建表保留，当前不参与乐观锁
     */
    @TableField("dbversion")
    private Integer dbversion;
}
