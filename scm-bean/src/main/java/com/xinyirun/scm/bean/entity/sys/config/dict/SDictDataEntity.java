package com.xinyirun.scm.bean.entity.sys.config.dict;

import com.baomidou.mybatisplus.annotation.*;
import com.xinyirun.scm.bean.entity.base.entity.v1.BaseEntity;
import com.xinyirun.scm.common.annotations.DataChangeEntityAnnotation;
import com.xinyirun.scm.common.annotations.DataChangeLabelAnnotation;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.experimental.Accessors;

import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * <p>
 * 字典数据表
 * </p>
 *
 * @author zxh
 * @since 2019-08-23
 */
@Data
@EqualsAndHashCode(callSuper = false)
@Accessors(chain = true)
@DataChangeEntityAnnotation(
        value = "字典数据表",
        type = "com.xinyirun.scm.core.system.serviceimpl.log.datachange.sysconfig.dict.DataChangeStrategySDictDataEntityServiceImpl")
@TableName("s_dict_data")
public class SDictDataEntity extends BaseEntity<SDictDataEntity> implements Serializable {

    private static final long serialVersionUID = -7176009605501263947L;
    @TableId(value = "id", type = IdType.AUTO)
    private Long id;

    /**
     * 本表流水号
     *
     * 由编码管理表按 s_dict_data 逐行取号生成，仅标识这一条键值记录；
     * 字典编码不在此列，取 dict_type_code。
     */
    @DataChangeLabelAnnotation("编码流水号")
    @TableField("code")
    private String code;

    /**
     * 所属字典的类型编码
     *
     * 与 s_dict_type.code 同值，页面按字典编码查询键值时用这一列；
     * code 列改存本表流水号后，业务侧不再拿 code 当字典编码用。
     */
    @DataChangeLabelAnnotation("字典编码")
    @TableField("dict_type_code")
    private String dict_type_code;

    /**
     * 字典类型表id主键
     */
    @DataChangeLabelAnnotation("所属类型ID")
    @TableField("dict_type_id")
    private Long dict_type_id;

    /**
     * 字典排序
     */
    @DataChangeLabelAnnotation("字典排序")
    @TableField("sort")
    private Integer sort;

    /**
     * 字典标签
     */
    @DataChangeLabelAnnotation("字典标签")
    @TableField("label")
    private String label;

    /**
     * 字典键值
     */
    @DataChangeLabelAnnotation("字典键值")
    @TableField("dict_value")
    private String dict_value;

    /**
     * 说明
     */
    @DataChangeLabelAnnotation("说明")
    @TableField("descr")
    private String descr;

    /**
     * 额外配置1～4
     */
    @DataChangeLabelAnnotation("扩展配置1")
    @TableField("extra1")
    private String extra1;
    @DataChangeLabelAnnotation("扩展配置2")
    @TableField("extra2")
    private String extra2;
    @DataChangeLabelAnnotation("扩展配置3")
    @TableField("extra3")
    private String extra3;
    @DataChangeLabelAnnotation("扩展配置4")
    @TableField("extra4")
    private String extra4;

    /**
     * 是否删除
     */
    @DataChangeLabelAnnotation("是否删除")
    @TableField(value = "is_del", fill = FieldFill.INSERT)
    private Boolean is_del;

    @TableField(value="c_id", fill = FieldFill.INSERT, updateStrategy = FieldStrategy.NOT_EMPTY)
    private Long c_id;

    @TableField(value="c_time", fill = FieldFill.INSERT, updateStrategy = FieldStrategy.NOT_EMPTY)
    private LocalDateTime c_time;

    @TableField(value="u_id", fill = FieldFill.INSERT_UPDATE)
    private Long u_id;

    @TableField(value="u_time", fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime u_time;

    /**
     * 数据版本，乐观锁使用
     */
    @Version
    @TableField(value="dbversion")
    private Integer dbversion;


}
