package com.xinyirun.scm.core.system.service.sys.config.dict;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.spring.service.IService;
import com.xinyirun.scm.bean.entity.sys.config.dict.SDictTypeEntity;
import com.xinyirun.scm.bean.system.ao.result.InsertResultAo;
import com.xinyirun.scm.bean.system.ao.result.UpdateResultAo;
import com.xinyirun.scm.bean.system.vo.common.export.ExportFieldVo;
import com.xinyirun.scm.bean.system.vo.sys.config.dict.SDictTypeExportVo;
import com.xinyirun.scm.bean.system.vo.sys.config.dict.SDictTypeListResultVo;
import com.xinyirun.scm.bean.system.vo.sys.config.dict.SDictTypeStatisticsVo;
import com.xinyirun.scm.bean.system.vo.sys.config.dict.SDictTypeVo;

import java.util.List;

/**
 * <p>
 * 字典类型表、字典主表 服务类
 * </p>
 *
 * @author zxh
 * @since 2019-08-23
 */
public interface ISDictTypeService extends IService<SDictTypeEntity> {
    /**
     * 获取列表，页面查询
     *
     * 返回值用视图对象承接，实体类只用于新增、修改、删除。
     *
     * @param searchCondition 查询条件
     * @return 分页数据，以及本次实际生效的排序
     */
    SDictTypeListResultVo selectPage(SDictTypeVo searchCondition) ;

    /**
     * 获取所有数据
     *
     * @param searchCondition 查询条件
     * @return 字典类型数据，每行带最后修改人的姓名
     */
    List<SDictTypeVo> select(SDictTypeVo searchCondition) ;

    /**
     * 统计总条数、正常使用条数、已停用条数
     *
     * @param searchCondition 查询条件，只使用编码与名称，不使用启用状态
     * @return 三个统计数字
     */
    SDictTypeStatisticsVo selectStatistics(SDictTypeVo searchCondition);

    /**
     * 获取所选id的数据
     */
    List<SDictTypeVo> selectIdsIn(List<SDictTypeVo> searchCondition) ;

    /**
     * 批量导入
     */
    boolean saveBatches(List<SDictTypeEntity> entityList);

    /**
     * 批量删除复原
     * @param searchCondition
     * @return
     */
    void deleteByIdsIn(List<SDictTypeVo> searchCondition);

    /**
     * 插入一条记录，同时把 vo 里的键值明细逐行写入子表
     * @param vo 字典类型与键值明细
     * @return 主表写入行数
     */
    InsertResultAo<Integer> insert(SDictTypeVo vo);

    /**
     * 更新一条记录，同时把 vo 里的键值明细逐行写入子表
     * @param vo 字典类型与键值明细，id 必填
     * @return 主表写入行数
     */
    UpdateResultAo<Integer> update(SDictTypeVo vo);

    /**
     * 通过code查询；修改时传自身id，把自身那条排除在查重结果外
     *
     * @param code 字典类型编码
     * @param selfId 修改时排除自身的id，新增传null
     * @return 同编码的字典类型
     */
    List<SDictTypeVo> selectByCode(String code, Long selfId);

    /**
     * 为excel做的check，仅仅是为了尝试是否能够反射调用
     * @param vo
     * @return
     */
    Boolean testCheck(SDictTypeEntity vo);

    /**
     * 部分 导出
     * @param searchConditionList
     * @return
     */
    List<SDictTypeExportVo> selectListExport(List<SDictTypeVo> searchConditionList);

    /**
     * 全部导出
     * @param searchCondition
     * @return
     */
    List<SDictTypeExportVo> selectAllExport(SDictTypeVo searchCondition);

    /**
     * 按查询条件取导出用的主表数据
     *
     * 与列表用同一套筛选条件。
     *
     * @param searchCondition 查询条件
     * @return 字典类型数据
     */
    List<SDictTypeVo> selectForExport(SDictTypeVo searchCondition);

    /**
     * 查询已经进缓存的字典类型编码
     *
     * @return 已缓存的字典类型编码
     */
    List<String> selectCachedCodes();

    /**
     * 清空字典类型缓存
     *
     * @return 是否清理成功
     */
    boolean refreshCache();

    /**
     * 清除单个字典类型的缓存项
     *
     * 缓存项按「缓存名 + 租户数据源名 + 字典类型编码」存放，这里只删当前这条，
     * 下一次读取该字典时由缓存注解重新查库写入。
     *
     * @param code 字典类型编码，不能为空
     * @return 是否执行了清除，缓存对象不存在时返回否
     */
    boolean evictCache(String code);

    /**
     * 取导出弹窗用的字段清单：字典类型主表一组、字典键值明细一组
     *
     * 主表字段来自页面列配置，明细字段来自明细表自身的列定义；页面编码由后端写死，
     * 不接受调用方传参，避免把别的页面的操作列也当成可导出字段。
     * 导出的字段校验复用同一份清单，前后端认的是同一个字段集合。
     *
     * @return 两组字段清单
     */
    ExportFieldVo exportFields();
}
