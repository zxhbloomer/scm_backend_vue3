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
 * 列模板库。
 *
 * <p>一行是一条模板：把一组自定义列连同各自的编排内容整体存下来，下次在列设置里一次插入。
 * 字段与 s_column_template 的 14 列逐字对应，不为显示另加字段；需要给人看的拼接内容由 VO 承担。
 */
@Data
@EqualsAndHashCode(callSuper = false)
@Accessors(chain = true)
@TableName("s_column_template")
public class SColumnTemplateEntity implements Serializable {

    private static final long serialVersionUID = 202612010001L;

    /**
     * 主键
     */
    @TableId(value = "id", type = IdType.AUTO)
    private Long id;

    /**
     * 所属页面标识，恒为列设置弹窗传入的页面标识；同一页面下的模板才互相可见
     */
    @TableField("page_code")
    private String page_code;

    /**
     * 归属人；我的模板记当前登录员工的 staff_id，系统模板恒为 0
     */
    @TableField("staff_id")
    private Long staff_id;

    /**
     * 0 我的模板，1 系统模板
     */
    @TableField("is_system")
    private Integer is_system;

    /**
     * 模板名称，同一页面、同一归属下不允许重名
     */
    @TableField("tpl_name")
    private String tpl_name;

    /**
     * 说明，写清这套列适用什么场景
     */
    @TableField("remark")
    private String remark;

    /**
     * 模板包含的列数，保存时按 payload 里的 columns 算出，用于列表展示
     */
    @TableField("column_count")
    private Integer column_count;

    /**
     * 列定义快照 JSON，含 schemaVersion 与 columns，每列的列名、宽度与编排内容都在里面
     */
    @TableField("payload")
    private String payload;

    /**
     * 预览示例行：单个行对象 JSON，只保留模板引用到的字段，用于在卡片上直接渲染出内容
     */
    @TableField("sample_json")
    private String sample_json;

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
     * 更新时间；新增与覆盖都写当前时间，列表按它倒序排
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
