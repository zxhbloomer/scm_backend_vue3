package com.xinyirun.scm.bean.system.vo.sys.table;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonInclude;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;

import java.io.Serial;
import java.io.Serializable;
import java.time.LocalDateTime;
import java.util.List;

/**
 * <p>
 * 
 * </p>
 *
 * @author xinyirun
 * @since 2022-08-29
 */
@Data
@NoArgsConstructor
@EqualsAndHashCode(callSuper=false)
public class STableColumnConfigVo implements Serializable {

    @Serial
    private static final long serialVersionUID = 894673106728122520L;
    
    private Integer id;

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
     * 排序
     */
    private Integer sort;

    /**
     * 默认排序方向：asc 升序、desc 降序，空表示未设置。
     * 与上面的 sort 含义不同：sort 是这一列在表格里的显示顺序，sort_dir 表示这一页默认按这一列、按哪个方向排序
     */
    private String sort_dir;

    /**
     * 排序的最大最小值
     */
    private Integer max_sort;
    private Integer min_sort;

    /**
     * 系统保留列：1 表示系统列（序号、操作），0 或空表示普通列
     */
    private Boolean fix;

    /**
     * 固定位置：left 靠左固定、right 靠右固定、空 不固定
     */
    private String pin;

    /**
     * 是否显示
     */
    private Boolean is_enable;

    /**
     * 是否删除
     */
    private Boolean is_delete;

    /**
     * 名称
     */
    private String table_name;

    /**
     * 页面code
     */
    private String page_code;

    /**
     * 类型：基本上页面只有一个table，如果出现两个table则需要区分
     */
    private String type;

    /**
     * 开始列
     */
    private Integer start_column_index;

    /**
     * 员工id；列设置按人保存时用来出参，与实体和表列同为 Long
     */
    private Long staff_id;

    /**
     * 创建时间
     */
    private LocalDateTime c_time;

    /**
     * 修改时间
     */
    private LocalDateTime u_time;

    /**
     * 创建人id
     */
    private Long c_id;

    /**
     * 修改人id
     */
    private Long u_id;

    /**
     * 数据版本，乐观锁使用
     */
    private Integer dbversion;

    /**
     * 是否为分组：0-普通列，1-分组
     */
    private Integer is_group;

    /**
     * 列性质：0 数据列，可以从行数据取值，导出时带上；1 非数据列，操作按钮列、页面自己算出来的展示列、分组父列，导出时跳过；2 用户自定义列，内容由编排决定，导出与整表配置一起跳过
     */
    private String column_type;

    /**
     * 是否为系统预置的自定义列：1 是，0 否。
     * 这类列由程序预置、用户不能删除；只对 column_type = 2 的行有意义
     */
    private Boolean is_system;

    /**
     * 分组子项列表 - 当is_group=1时，包含该分组内的所有列配置
     */
    private List<STableColumnConfigVo> groupChildren;
    
    /**
     * 显示索引 - 用于分组子项排序，前端传递的displayIndex值
     */
    private Integer displayIndex;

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
     * 新增列的临时标识，前端一次保存内唯一；保存后从映射表换回正式列名
     */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    private String client_key;

}
