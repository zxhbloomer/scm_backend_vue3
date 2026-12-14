package com.xinyirun.scm.bean.entity.sys.table;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.experimental.Accessors;

import java.io.Serializable;

/**
 * <p>
 * 
 * </p>
 *
 * @author xinyirun
 * @since 2022-08-29
 */
@Data
@EqualsAndHashCode(callSuper = false)
@Accessors(chain = true)
@TableName("s_table_column_config")
public class STableColumnConfigEntity implements Serializable {

    private static final long serialVersionUID = -6934386302210997740L;

    @TableId(value = "id", type = IdType.AUTO)
    private Integer id;

    /**
     * 表格code
     */
    @TableField("table_code")
    private String table_code;

    /**
     * 员工id，列设置按人保存
     */
    @TableField("staff_id")
    private Long staff_id;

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
     * 排序
     */
    @TableField("sort")
    private Integer sort;

    /**
     * 默认排序方向：asc 升序、desc 降序，空表示未设置
     */
    @TableField("sort_dir")
    private String sort_dir;

    /**
     * 系统保留列：1 表示系统列（序号、操作），0 或空表示普通列
     */
    @TableField("fix")
    private Boolean fix;

    /**
     * 固定位置：left 靠左固定、right 靠右固定、空 不固定
     */
    @TableField("pin")
    private String pin;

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
     * 是否为分组：0-普通列，1-分组
     */
    @TableField("is_group")
    private Integer is_group;

    /**
     * 列性质：0 数据列，可以从行数据取值，导出时带上；1 非数据列，操作按钮列、页面自己算出来的展示列、分组父列，导出时跳过；2 用户自定义列，内容由编排决定，导出与整表配置一起跳过
     */
    @TableField("column_type")
    private String column_type;

    /**
     * 是否为系统预置的自定义列：1 是，0 否。
     * 只对 column_type = 2 的行有意义，这类列由程序预置、用户不能删除；
     * 与 fix 管的对象不同，fix 管的是序号、操作这类模板列，两者不互相推导。
     */
    @TableField("is_system")
    private Boolean is_system;
}
