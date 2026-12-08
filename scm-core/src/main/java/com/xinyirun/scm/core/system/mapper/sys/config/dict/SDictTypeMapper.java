package com.xinyirun.scm.core.system.mapper.sys.config.dict;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.xinyirun.scm.bean.entity.sys.config.dict.SDictTypeEntity;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.xinyirun.scm.bean.system.vo.sys.config.dict.SDictTypeExportVo;
import com.xinyirun.scm.bean.system.vo.sys.config.dict.SDictTypeStatisticsVo;
import com.xinyirun.scm.bean.system.vo.sys.config.dict.SDictTypeVo;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.springframework.stereotype.Repository;

import java.util.List;

/**
 * <p>
 * 字典类型表、字典主表 Mapper 接口
 * </p>
 *
 * @author zxh
 * @since 2019-08-23
 */
@Repository
public interface SDictTypeMapper extends BaseMapper<SDictTypeEntity> {
    /**
     * 页面查询列表
     *
     * 连接员工表取最后修改人的姓名，让列表可以直接显示是谁改的，不必再单独查一次员工信息。
     * 编码、名称、启用状态三个条件都是传了才参与过滤，不传就当没有这个条件。
     *
     * @param page 分页参数
     * @param searchCondition 查询条件
     * @return 分页后的字典类型数据
     */
    // 计算列排序：内容由 service 用 FormulaSqlCompiler 编译并再校验一次，不来自请求参数
    @Select("""
        <script>
            SELECT
                t.*,
                ms.name as u_name,
                cs.name as c_name
            FROM s_dict_type t
                LEFT JOIN m_staff ms ON ms.id = t.u_id
                LEFT JOIN m_staff cs ON cs.id = t.c_id
            WHERE true
                <if test="p1.code != null and p1.code != ''">
                    AND t.code LIKE CONCAT('%', #{p1.code}, '%')
                </if>
                <if test="p1.name != null and p1.name != ''">
                    AND t.name LIKE CONCAT('%', #{p1.name}, '%')
                </if>
                <if test="p1.is_del != null">
                    AND t.is_del = #{p1.is_del}
                </if>
                <if test="p1.calcSortSql != null and p1.calcSortSql != ''">
                    ORDER BY ${p1.calcSortSql}
                </if>
        </script>
        """)
    IPage<SDictTypeVo> selectPage(Page page, @Param("p1") SDictTypeVo searchCondition );

    /**
     * 按条件获取所有数据，没有分页
     *
     * 与分页查询用同一套条件，同样带出最后修改人的姓名。
     *
     * @param searchCondition 查询条件
     * @return 字典类型数据
     */
    @Select("""
        <script>
            SELECT
                t.*,
                ms.name as u_name,
                cs.name as c_name
            FROM s_dict_type t
                LEFT JOIN m_staff ms ON ms.id = t.u_id
                LEFT JOIN m_staff cs ON cs.id = t.c_id
            WHERE true
                <if test="p1.code != null and p1.code != ''">
                    AND t.code LIKE CONCAT('%', #{p1.code}, '%')
                </if>
                <if test="p1.name != null and p1.name != ''">
                    AND t.name LIKE CONCAT('%', #{p1.name}, '%')
                </if>
                <if test="p1.is_del != null">
                    AND t.is_del = #{p1.is_del}
                </if>
        </script>
        """)
    List<SDictTypeVo> select(@Param("p1") SDictTypeVo searchCondition );

    /**
     * 按查询条件统计总条数、正常使用条数、已停用条数
     *
     * 编码、名称、启用状态三个条件都是传了才参与过滤，与分页查询用同一套条件，
     * 这样页面上的统计数字对应当前的查询结果，不会一直是全部数据的汇总。
     * 一行数据都没有时合计值为 null，用 coalesce 转成零，避免页面显示空白。
     *
     * @param searchCondition 查询条件
     * @return 三个统计数字
     */
    @Select("""
        <script>
            SELECT
                count(*) as total,
                coalesce(sum(CASE WHEN t.is_del = 0 THEN 1 ELSE 0 END), 0) as normal,
                coalesce(sum(CASE WHEN t.is_del = 1 THEN 1 ELSE 0 END), 0) as disabled
            FROM s_dict_type t
            WHERE true
                <if test="p1.code != null and p1.code != ''">
                    AND t.code LIKE CONCAT('%', #{p1.code}, '%')
                </if>
                <if test="p1.name != null and p1.name != ''">
                    AND t.name LIKE CONCAT('%', #{p1.name}, '%')
                </if>
                <if test="p1.is_del != null">
                    AND t.is_del = #{p1.is_del}
                </if>
        </script>
        """)
    SDictTypeStatisticsVo selectStatistics(@Param("p1") SDictTypeVo searchCondition );

    /**
     * 没有分页，按id筛选条件
     * @param searchCondition
     * @return
     */
    @Select("""
        <script>
            SELECT t.*
            FROM s_dict_type t
            WHERE t.id IN
            <foreach collection='p1' item='item' index='index' open='(' separator=',' close=')'>
                #{item.id}
            </foreach>
        </script>
        """)
    List<SDictTypeVo> selectIdsIn(@Param("p1") List<SDictTypeVo> searchCondition );

    /**
     * 按编码获取数据，用于编码查重。
     * @param code 字典类型编码
     * @param selfId 修改时排除自身的id，新增传null
     * @return 同编码的字典类型
     */
    @Select("""
        SELECT t.*
        FROM s_dict_type t
        WHERE true
            AND t.code = #{p1}
            AND (t.id <> #{p2,jdbcType=BIGINT} OR #{p2,jdbcType=BIGINT} IS NULL)
        """)
    List<SDictTypeVo> selectByCode(@Param("p1") String code, @Param("p2") Long selfId);

    /**
     * 部分导出
     * @param searchConditionList
     * @return
     */
    @Select("""
        <script>
            SELECT
                t.name,
                t.code,
                t.descr,
                if(t.is_del, '已删除', '未删除') is_del,
                t.u_time,
                @row_num:= @row_num + 1 as no
            FROM s_dict_type t, (SELECT @row_num:=0) t3
            WHERE t.id IN
            <foreach collection='p1' item='item' index='index' open='(' separator=',' close=')'>
                #{item.id}
            </foreach>
        </script>
        """)
    List<SDictTypeExportVo> selectListExport(@Param("p1") List<SDictTypeVo> searchConditionList);


    /**
     * 全部导出
     *
     * 编码、名称、启用状态三个条件都是传了才参与过滤，与列表用同一套条件。
     *
     * @param searchCondition 查询条件
     * @return 导出用的字典类型数据
     */
    @Select("""
        <script>
            SELECT
                t.name,
                t.code,
                t.descr,
                if(t.is_del, '已删除', '未删除') is_del,
                t.u_time,
                @row_num:= @row_num + 1 as no
            FROM s_dict_type t, (SELECT @row_num:=0) t3
            WHERE true
                <if test='p1.code != null and p1.code.length() > 0'>
                    AND t.code LIKE CONCAT('%', #{p1.code}, '%')
                </if>
                <if test='p1.name != null and p1.name.length() > 0'>
                    AND t.name LIKE CONCAT('%', #{p1.name}, '%')
                </if>
                <if test='p1.is_del != null'>
                    AND t.is_del = #{p1.is_del}
                </if>
        </script>
        """)
    List<SDictTypeExportVo> selectAllExport(@Param("p1") SDictTypeVo searchCondition);

    /**
     * 按查询条件取导出用的主表数据
     *
     * 与列表用同一套筛选条件，排序按更新时间倒序，与列表默认顺序一致。
     *
     * @param searchCondition 查询条件
     * @return 字典类型数据
     */
    @Select("""
        <script>
            SELECT
                t.id,
                t.code,
                t.name,
                t.descr,
                t.is_del,
                t.u_time,
                ms.name as u_name
            FROM s_dict_type t
                LEFT JOIN m_staff ms ON ms.id = t.u_id
            WHERE true
                <if test='p1.code != null and p1.code.length() > 0'>
                    AND t.code LIKE CONCAT('%', #{p1.code}, '%')
                </if>
                <if test='p1.name != null and p1.name.length() > 0'>
                    AND t.name LIKE CONCAT('%', #{p1.name}, '%')
                </if>
                <if test='p1.is_del != null'>
                    AND t.is_del = #{p1.is_del}
                </if>
            ORDER BY t.u_time DESC, t.id DESC
        </script>
        """)
    List<SDictTypeVo> selectForExport(@Param("p1") SDictTypeVo searchCondition);
}
