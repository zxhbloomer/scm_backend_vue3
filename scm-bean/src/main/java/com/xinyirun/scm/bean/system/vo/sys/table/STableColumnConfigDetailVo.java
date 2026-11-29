package com.xinyirun.scm.bean.system.vo.sys.table;

import com.fasterxml.jackson.annotation.JsonIgnore;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;

import java.io.Serial;
import java.io.Serializable;

/**
 * <p>
 * 表格列配置详情VO
 * </p>
 *
 * @author xinyirun
 * @since 2025-01-08
 */
@Data
@NoArgsConstructor
@EqualsAndHashCode(callSuper = false)
public class STableColumnConfigDetailVo implements Serializable {

    @Serial
    private static final long serialVersionUID = 8372562758391067483L;

    private Integer id;

    /**
     * 关联config表ID
     */
    private Integer config_id;

    /**
     * 表格code
     */
    private String table_code;

    /**
     * 表格id
     */
    private Integer table_id;

    /**
     * 字段名
     */
    private String name;

    /**
     * 表头名
     */
    private String label;

    /**
     * 是否显示
     */
    private Boolean is_enable;

    /**
     * 是否删除
     */
    private Boolean is_delete;

    /**
     * 排序，分组内子列的先后顺序
     */
    private Integer sort;

    /**
     * 列性质：0 数据列，可以从行数据取值，导出时带上；1 非数据列，操作按钮列、页面自己算出来的展示列、分组父列，导出时跳过；2 用户自定义列，内容由编排决定，导出与整表配置一起跳过
     */
    private String column_type;

    /**
     * 自定义列的编排配置；模板列没有编排，保存时也不读取这一项
     */
    private STableColumnRenderVo render;

    /**
     * 库里读出的编排原文，只在服务端组装 render 时用，不进接口返回
     */
    @JsonIgnore
    private String panel_json;

    /**
     * 编排的数据版本，随编排一起读出，只在服务端组装 render 时用；分组子列同样要能报保存冲突
     */
    @JsonIgnore
    private Integer dbversion;
}