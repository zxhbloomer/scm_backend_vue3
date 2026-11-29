package com.xinyirun.scm.core.system.mapper.sys.table;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.xinyirun.scm.bean.entity.sys.table.STableColumnRenderEntity;
import com.xinyirun.scm.bean.system.vo.sys.table.STableColumnRenderVo;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;
import org.springframework.stereotype.Repository;

import java.util.List;

/**
 * 表格自定义列编排 Mapper。
 *
 * <p>关联键固定用表格编码加列名：列配置保存时整份删后重建，主键不可复用。
 */
@Repository
@Mapper
public interface STableColumnRenderMapper extends BaseMapper<STableColumnRenderEntity> {

    /**
     * 查当前员工在一张表上已有的编排行，取主键、列名与版本号，供差异写入判断。
     */
    @Select("""
        SELECT
            t1.id,
            t1.column_name,
            t1.dbversion
        FROM
            s_table_column_render t1
        WHERE TRUE
            AND t1.table_code = #{tableCode,jdbcType=VARCHAR}
            AND t1.staff_id = #{staffId,jdbcType=BIGINT}
        ORDER BY t1.id
        """)
    List<STableColumnRenderVo> selectByTableCode(@Param("tableCode") String tableCode,
                                                 @Param("staffId") Long staffId);

    /**
     * 写入一条新编排，归到指定员工名下。
     *
     * <p>审计时间与版本号在库里取，实体走缺省插入策略时不会带上这些列。
     */
    @Insert("""
        INSERT INTO s_table_column_render
            (table_code, column_name, staff_id, panel_json, c_time, u_time, dbversion)
        VALUES
            (#{tableCode,jdbcType=VARCHAR},
             #{columnName,jdbcType=VARCHAR},
             #{staffId,jdbcType=BIGINT},
             #{panelJson,jdbcType=LONGVARCHAR},
             NOW(),
             NOW(),
             1)
        """)
    int insertPanel(@Param("tableCode") String tableCode,
                    @Param("columnName") String columnName,
                    @Param("panelJson") String panelJson,
                    @Param("staffId") Long staffId);

    /**
     * 按表格编码、列名加员工改一条编排，带版本号做并发判断。
     *
     * <p>员工条件与版本号同时命中才更新，避免改写别人的编排。
     *
     * @returns 影响行数，0 表示这条编排已被别人改过
     */
    @Update("""
        UPDATE s_table_column_render
        SET panel_json = #{panelJson,jdbcType=LONGVARCHAR},
            u_time = NOW(),
            dbversion = dbversion + 1
        WHERE TRUE
            AND table_code = #{tableCode,jdbcType=VARCHAR}
            AND column_name = #{columnName,jdbcType=VARCHAR}
            AND staff_id = #{staffId,jdbcType=BIGINT}
            AND dbversion = #{dbversion,jdbcType=INTEGER}
        """)
    int updatePanel(@Param("tableCode") String tableCode,
                    @Param("columnName") String columnName,
                    @Param("panelJson") String panelJson,
                    @Param("dbversion") Integer dbversion,
                    @Param("staffId") Long staffId);

    /**
     * 删掉当前员工在一张表上的全部编排，重置配置时使用。
     */
    @Delete("""
        DELETE FROM s_table_column_render
        WHERE TRUE
            AND table_code = #{tableCode,jdbcType=VARCHAR}
            AND staff_id = #{staffId,jdbcType=BIGINT}
        """)
    void deleteByTableCode(@Param("tableCode") String tableCode,
                           @Param("staffId") Long staffId);

    /**
     * 删掉当前员工名下指定的编排行，保存时清理已不存在的列。
     *
     * <p>列名为空集合时不应调用本方法，避免拼出无条件删除。
     */
    @Delete("""
        <script>
        DELETE FROM s_table_column_render
        WHERE TRUE
            AND table_code = #{tableCode,jdbcType=VARCHAR}
            AND staff_id = #{staffId,jdbcType=BIGINT}
            AND column_name IN
            <foreach collection="columnNames" item="item" open="(" separator="," close=")">
                #{item,jdbcType=VARCHAR}
            </foreach>
        </script>
        """)
    void deleteByColumnNames(@Param("tableCode") String tableCode,
                             @Param("columnNames") List<String> columnNames,
                             @Param("staffId") Long staffId);
}
