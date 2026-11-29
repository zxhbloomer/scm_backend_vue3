package com.xinyirun.scm.core.system.mapper.sys.table;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.xinyirun.scm.bean.entity.sys.table.STableColumnConfigEntity;
import com.xinyirun.scm.bean.system.vo.sys.table.STableColumnConfigDetailVo;
import com.xinyirun.scm.bean.system.vo.sys.table.STableColumnConfigVo;
import com.xinyirun.scm.core.system.config.mybatis.typehandlers.TableColumnDetailListTypeHandler;
import org.apache.ibatis.annotations.*;
import org.springframework.stereotype.Repository;

import java.util.List;

/**
 * <p>
 *  Mapper 接口
 * </p>
 *
 * @author xinyirun
 * @since 2022-08-29
 */
@Repository
public interface STableColumnConfigMapper extends BaseMapper<STableColumnConfigEntity> {

    /**
     * 查看页面查询列表，只取当前员工本人的列设置
     */
    @Select("""
        SELECT 
            t1.id,
            t1.NAME,
            t1.label,
            t1.sort,
            t1.fix,
            t1.pin,
            t2.NAME table_name,
            t2.page_code,
            t2.type,
            t2.start_column_index,
            t1.is_enable,
            t1.is_delete,
            t1.is_group,
            t1.column_type
        FROM 
            s_table_column_config t1
            INNER JOIN s_table_config t2 ON t1.table_code = t2.CODE
        WHERE TRUE
            AND t2.page_code = #{p1.page_code,jdbcType=VARCHAR}
            AND t1.staff_id = #{staffId,jdbcType=BIGINT}
            AND (t1.is_enable = #{p1.is_enable,jdbcType=BOOLEAN} or #{p1.is_enable,jdbcType=BOOLEAN} is null)
        ORDER BY t1.sort, t1.id
        """)
    List<STableColumnConfigVo> list(@Param("p1") STableColumnConfigVo searchCondition,
                                    @Param("staffId") Long staffId);

    /**
     * 删除列表数据 - 基于页面代码和员工ID，只删当前员工本人的配置
     */
    @Delete("""
        DELETE t1
        FROM 
            s_table_column_config t1
            INNER JOIN s_table_config t2 ON t1.table_code = t2.CODE
        WHERE TRUE
            AND t2.page_code = #{p1.page_code,jdbcType=VARCHAR}
            AND t1.staff_id = #{staffId,jdbcType=BIGINT}
        """)
    void delete(@Param("p1") STableColumnConfigVo searchCondition,
                @Param("staffId") Long staffId);

    /**
     * check用户数据是否与original数据一致
     * 注意：此方法已废弃，因为已删除original表相关逻辑
     */
    @Deprecated
    default Boolean check(@Param("p1") STableColumnConfigVo condition) {
        // original表相关逻辑已删除，直接返回true
        return true;
    }


    /**
     * 查询指定分组的详情数据 
     * 简化查询逻辑：直接根据config_id查询，权限校验在上层已完成
     */
    @Select("""
        SELECT 
            t1.id,
            t1.config_id,
            t1.table_code,
            t1.table_id,
            t1.NAME,
            t1.label,
            t1.is_enable,
            t1.is_delete,
            t1.sort,
            t1.column_type,
            t2.panel_json,
            t2.dbversion
        FROM 
            s_table_column_config_detail t1
            LEFT JOIN s_table_column_render t2
                ON t2.table_code = t1.table_code
                AND t2.column_name = t1.NAME
                AND t2.staff_id = #{staffId,jdbcType=BIGINT}
        WHERE 
            t1.config_id = #{configId,jdbcType=INTEGER}
        ORDER BY t1.sort ASC, t1.id ASC
        """)
    List<STableColumnConfigDetailVo> listGroupChildren(@Param("configId") Integer configId,
                                                       @Param("staffId") Long staffId);

    /**
     * 判断列名是否属于这张表，主表与明细表一起找。
     *
     * <p>保存时列行会被整份删后重建，所以必须在删除之前判断，避免跨表挪用列名。
     */
    @Select("""
        SELECT t1.NAME
        FROM
            (
                SELECT CONVERT(c.NAME USING utf8mb4) COLLATE utf8mb4_general_ci AS NAME,
                       CONVERT(c.table_code USING utf8mb4) COLLATE utf8mb4_general_ci AS table_code
                FROM s_table_column_config c
                UNION ALL
                SELECT CONVERT(d.NAME USING utf8mb4) COLLATE utf8mb4_general_ci AS NAME,
                       CONVERT(d.table_code USING utf8mb4) COLLATE utf8mb4_general_ci AS table_code
                FROM s_table_column_config_detail d
            ) t1
        WHERE TRUE
            AND t1.table_code = CONVERT(#{tableCode,jdbcType=VARCHAR} USING utf8mb4) COLLATE utf8mb4_general_ci
            AND t1.NAME = CONVERT(#{name,jdbcType=VARCHAR} USING utf8mb4) COLLATE utf8mb4_general_ci
        LIMIT 1
        """)
    String selectNameByTableCode(@Param("tableCode") String tableCode,
                                 @Param("name") String name);

    /**
     * 查询页面列配置主表数据，只取当前员工本人的列设置
     * 分组详情数据在ServiceImpl中单独查询和设置；
     * 自定义列的编排一并带出，没有编排的行 panel_json 为空
     */
    @Select("""
        SELECT 
            t1.id,
            t1.table_code,
            t1.NAME,
            t1.label,
            t1.sort,
            t1.fix,
            t1.pin,
            t2.NAME table_name,
            t2.page_code,
            t2.type,
            t2.start_column_index,
            t1.is_enable,
            t1.is_delete,
            t1.is_group,
            t1.column_type,
            t3.panel_json,
            t3.dbversion
        FROM 
            s_table_column_config t1
            INNER JOIN s_table_config t2 ON t1.table_code = t2.CODE
            LEFT JOIN s_table_column_render t3
                ON t3.table_code = t1.table_code
                AND t3.column_name = t1.NAME
                AND t3.staff_id = #{staffId,jdbcType=BIGINT}
        WHERE TRUE
            AND t2.page_code = #{p1.page_code,jdbcType=VARCHAR}
            AND t1.staff_id = #{staffId,jdbcType=BIGINT}
            AND (t1.is_enable = #{p1.is_enable,jdbcType=BOOLEAN} or #{p1.is_enable,jdbcType=BOOLEAN} is null)
        ORDER BY t1.sort, t1.id
        """)
    List<STableColumnConfigVo> listWithDetails(@Param("p1") STableColumnConfigVo searchCondition,
                                               @Param("staffId") Long staffId);

}
