package com.xinyirun.scm.bean.entity.sys.table;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.experimental.Accessors;

import java.io.Serial;
import java.io.Serializable;

/**
 * <p>
 * 表格列配置详情表
 * </p>
 *
 * @author xinyirun
 * @since 2025-01-08
 */
@Data
@EqualsAndHashCode(callSuper = false)
@Accessors(chain = true)
@TableName("s_table_column_config_detail")
public class STableColumnConfigDetailEntity implements Serializable {

    @Serial
    private static final long serialVersionUID = -4387624534762946584L;

    @TableId(value = "id", type = IdType.AUTO)
    private Integer id;

    /**
     * 关联config表ID
     */
    @TableField("config_id")
    private Integer config_id;

    /**
     * 表格code
     */
    @TableField("table_code")
    private String table_code;

    /**
     * 表格id
     */
    @TableField("table_id")
    private Integer table_id;

    /**
     * 字段名
     */
    @TableField("name")
    private String name;

    /**
     * 表头名
     */
    @TableField("label")
    private String label;

    /**
     * 是否显示
     */
    @TableField("is_enable")
    private Boolean is_enable;

    /**
     * 是否删除
     */
    @TableField("is_delete")
    private Boolean is_delete;
    
    /**
     * 排序
     */
    @TableField("sort")
    private Integer sort;

    /**
     * 列性质：0 数据列，可以从行数据取值，导出时带上；1 非数据列，操作按钮列、页面自己算出来的展示列、分组父列，导出时跳过；2 用户自定义列，内容由编排决定，导出与整表配置一起跳过
     */
    @TableField("column_type")
    private String column_type;
}