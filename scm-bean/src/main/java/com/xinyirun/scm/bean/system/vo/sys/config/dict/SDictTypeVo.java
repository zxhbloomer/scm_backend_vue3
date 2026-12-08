package com.xinyirun.scm.bean.system.vo.sys.config.dict;

import com.xinyirun.scm.bean.system.ao.fs.UploadFileResultAo;
import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.xinyirun.scm.bean.system.vo.common.condition.PageCondition;

// import io.swagger.annotations.ApiModel;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;

import java.io.Serializable;
import java.time.LocalDateTime;
import java.util.List;

/**
 * @author zhangxh
 */
@Data
@NoArgsConstructor
// @ApiModel(value = "字典类型信息", description = "字典类型vo_bean")
@EqualsAndHashCode(callSuper=false)
public class SDictTypeVo extends UploadFileResultAo implements Serializable {

    private static final long serialVersionUID = 8149295048471235932L;

    /**
     * 主键
     */
    private Long id;

    /**
     * 字典名称
     */
    private String name;

    /**
     * 字典类型：唯一
     */
    private String code;

    /**
     * 说明
     */
    private String descr;

    /**
     * 是否删除
     */
    private Boolean is_del;

    /**
     * 租户代码
     */
    private String corp_code;

    /**
     * 租户名称
     */
    private String corp_name;

    private Long c_id;

    private LocalDateTime c_time;

    private Long u_id;

    private LocalDateTime u_time;

    /**
     * 数据版本，乐观锁使用
     */
    private Integer dbversion;

    /**
     * 最后修改人的姓名，来自员工表的姓名列，只在列表展示时使用，不对应字典类型表的字段
     */
    private String u_name;

    /**
     * 创建人的姓名，与 u_name 同源，用于列表里单独展示创建人
     */
    private String c_name;

    /**
     * 导出弹窗上次的偏好设置
     * 只在读取导出弹窗初始值时返回，为空时不参与接口出参
     */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    private SDictTypeSettingVo setting;

    /**
     * 换页条件
     */
    private PageCondition pageCondition;

    /**
     * 要按哪个自定义列排序：该列的 column_name，由前端列设置里选中的列带过来
     */
    private String calcColumn;

    /**
     * 计算列排序内容，形如 {@code 含税金额:desc}；后端据此编译成排序子句，前端不传则整表按默认排序
     */
    private String calcSort;

    /**
     * 计算列排序编译出来的 SQL 片段，只参与排序语句，不出参也不接受外部直接传值
     */
    @JsonIgnore
    private String calcSortSql;

    /**
     * 键值明细：新增、修改抽屉提交时一起带过来，保存时逐行写入 s_dict_data
     */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    private List<SDictDataVo> dictDataList;
}
