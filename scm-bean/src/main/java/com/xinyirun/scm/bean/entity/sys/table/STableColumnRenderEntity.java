package com.xinyirun.scm.bean.entity.sys.table;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.FieldStrategy;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.annotation.Version;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.experimental.Accessors;

import java.io.Serial;
import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 表格自定义列的编排配置。
 *
 * <p>一行对应一个用户自定义列（含自定义列组的父列），关联键是表格编码加列名：
 * 列配置表每次保存都会删后重建，行的主键不稳定，只能靠 name 认列。
 */
@Data
@EqualsAndHashCode(callSuper = false)
@Accessors(chain = true)
@TableName("s_table_column_render")
public class STableColumnRenderEntity implements Serializable {

    @Serial
    private static final long serialVersionUID = 5128374619283746501L;

    @TableId(value = "id", type = IdType.AUTO)
    private Long id;

    /**
     * 表格编码，对应 s_table_config.code
     */
    @TableField("table_code")
    private String table_code;

    /**
     * 列名，对应 s_table_column_config.name 或明细表的 name
     */
    @TableField("column_name")
    private String column_name;

    /**
     * 员工id，自定义列编排按人保存
     */
    @TableField("staff_id")
    private Long staff_id;

    /**
     * 编排 JSON，结构由前端设计器生成
     */
    @TableField("panel_json")
    private String panel_json;

    @TableField(value = "c_time", fill = FieldFill.INSERT, updateStrategy = FieldStrategy.NOT_EMPTY)
    private LocalDateTime c_time;

    @TableField(value = "c_id", fill = FieldFill.INSERT, updateStrategy = FieldStrategy.NOT_EMPTY)
    private Long c_id;

    /**
     * 修改时间
     */
    @TableField(value = "u_time", fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime u_time;

    /**
     * 修改人id
     */
    @TableField(value = "u_id", fill = FieldFill.INSERT_UPDATE)
    private Long u_id;

    /**
     * 数据版本，乐观锁使用
     */
    @Version
    @TableField(value = "dbversion")
    private Integer dbversion;
}
