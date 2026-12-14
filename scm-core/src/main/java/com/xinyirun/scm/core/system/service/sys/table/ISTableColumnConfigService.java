package com.xinyirun.scm.core.system.service.sys.table;

import com.baomidou.mybatisplus.spring.service.IService;
import com.xinyirun.scm.bean.entity.sys.table.STableColumnConfigEntity;
import com.xinyirun.scm.bean.system.vo.sys.table.STableColumnCheckVo;
import com.xinyirun.scm.bean.system.vo.sys.table.STableColumnConfigVo;
import com.xinyirun.scm.bean.system.vo.sys.table.STableColumnSaveResultVo;

import java.util.List;

/**
 * <p>
 *  服务类
 * </p>
 *
 * @author xinyirun
 * @since 2022-08-29
 */
public interface ISTableColumnConfigService extends IService<STableColumnConfigEntity> {

    /**
     * 查询页面表格配置信息
     * @param vo
     * @return
     */
    List<STableColumnConfigVo> list(STableColumnConfigVo vo);

    /**
     * 重置表格列配置并返回最新数据
     * 根据前端传来的配置数据，进行全删全插操作，然后返回最新的配置列表
     * @param configs 列配置数据
     * @param pageCode 页面代码
     * @return 重置后的配置列表
     */
    List<STableColumnConfigVo> resetTableColumnsAndReturn(List<STableColumnConfigVo> configs, String pageCode);

    /**
     * 比对库里的列配置与前端表格当前的列
     * 入参带页面编号和当前列名清单，出参给出新增、删除的列，以及整体是否有变化
     */
    STableColumnCheckVo check(STableColumnCheckVo vo);

    /**
     * 保存整份列配置，返回保存后的列与新增列的列名映射
     * 列行整份重建，主键会变化，前端不能靠旧主键推断新列
     * @param list 列配置数据，含自定义列的编排
     * @return 保存后的完整列与新增列的列名映射
     */
    STableColumnSaveResultVo saveListAndReturn(List<STableColumnConfigVo> list);

    /**
     * 把当前提交的整份列清单保存为页面系统默认列，并同步写入当前员工使其立即生效。
     * 系统默认只对从未保存过个人列配置的员工生效；恢复默认列设置也使用这份数据。
     *
     * @param list 列配置数据，含隐藏列、自定义列及编排、列名称
     * @return 当前员工保存后的列与新增列的列名映射
     */
    STableColumnSaveResultVo saveSystemDefaultAndReturn(List<STableColumnConfigVo> list);

}
