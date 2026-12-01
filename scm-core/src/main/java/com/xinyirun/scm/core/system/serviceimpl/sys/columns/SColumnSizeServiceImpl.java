package com.xinyirun.scm.core.system.serviceimpl.sys.columns;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.xinyirun.scm.bean.entity.sys.columns.SColumnSizeEntity;
import com.xinyirun.scm.bean.system.ao.result.DeleteResultAo;
import com.xinyirun.scm.bean.system.ao.result.UpdateResultAo;
import com.xinyirun.scm.bean.system.result.utils.v1.DeleteResultUtil;
import com.xinyirun.scm.bean.system.result.utils.v1.UpdateResultUtil;
import com.xinyirun.scm.bean.system.vo.sys.columns.SColumnSizeBatchVo;
import com.xinyirun.scm.bean.system.vo.sys.columns.SColumnSizeVo;
import com.xinyirun.scm.common.constant.SystemConstants;
import com.xinyirun.scm.common.exception.system.BusinessException;
import com.xinyirun.scm.core.system.mapper.sys.columns.SColumnSizeMapper;
import com.xinyirun.scm.core.system.service.sys.columns.ISColumnSizeService;
import com.xinyirun.scm.core.system.serviceimpl.base.v1.BaseServiceImpl;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;

/**
 * <p>
 * 表格列宽 服务实现类
 * </p>
 *
 * @author zxh
 * @since 2020-06-09
 */
@Slf4j
@Service
public class SColumnSizeServiceImpl extends BaseServiceImpl<SColumnSizeMapper, SColumnSizeEntity> implements
        ISColumnSizeService {

    /** 一次保存的列数上限，防止异常请求带来超长语句 */
    private static final int MAX_COLUMN_COUNT = 200;

    /** 列宽允许的最小值 */
    private static final int MIN_COLUMN_WIDTH = 60;

    /** 列宽允许的最大值 */
    private static final int MAX_COLUMN_WIDTH = 600;

    /** 批量插入每批的条数，与项目里其他批量保存保持一致 */
    private static final int SAVE_BATCH_SIZE = 500;

    @Autowired
    private SColumnSizeMapper mapper;

    @Autowired(required = false)
    private CacheManager cacheManager;

    /**
     * 获取列表，页面查询
     */
    @Cacheable(value = SystemConstants.CACHE_PC.CACHE_COLUMNS_TYPE,
            key = "T(com.xinyirun.scm.common.utils.datasource.DataSourceHelper).getCurrentDataSourceName() + '::' + #searchCondition.cache_key")
    @Override
    public List<SColumnSizeVo> getData(SColumnSizeVo searchCondition) {
        // 页面编号去空白后才查库：带空白的值与保存、删除写入的值不同，会查不到已存的宽度
        searchCondition.setPage_code(trimToNull(searchCondition.getPage_code()));
        List<SColumnSizeVo> rtnBean =  mapper.getColumnSizeByPageAndStaff(searchCondition);
        return rtnBean;
    }

    /**
     * 保存一整页的列宽。
     *
     * <p>同一事务内先按页面与员工删掉旧宽度，再按入参整批插入：提交的列表就是这一页最终的列宽，
     * 提交里没有的列等于不设宽度。校验全部在写库之前完成，任何一项不合格都不动已有数据。
     *
     * @param batch 页面编号、员工号与要保留的列宽明细
     * @return 保存结果
     */
    @CacheEvict(value = SystemConstants.CACHE_PC.CACHE_COLUMNS_TYPE,
                key = "T(com.xinyirun.scm.common.utils.datasource.DataSourceHelper).getCurrentDataSourceName() + '::' + #batch.cache_key")
    @Transactional(rollbackFor = Exception.class)
    @Override
    public UpdateResultAo<Boolean> savePageColumnSizeBatch(SColumnSizeBatchVo batch) {
        String pageCode = trimToNull(batch == null ? null : batch.getPage_code());
        if (pageCode == null) {
            throw new BusinessException("page_code 不能为空");
        }
        Long staffId = batch.getStaff_id();
        if (staffId == null) {
            throw new BusinessException("未取到登录用户，无法保存列宽");
        }
        List<SColumnSizeVo> items = batch.getItems();
        if (items == null) {
            // 请求体里没有 items 与显式传空数组不是一回事：前者要拒绝，否则旧客户端的单条请求会把整页宽度删光。
            throw new BusinessException("items 不能为空，清空请显式传空数组");
        }
        // 先去掉 null 元素再数条数：全 null 的请求按「没提交内容」拒绝，不按条数超限报错。
        List<SColumnSizeVo> submittedItems = new ArrayList<>();
        for (SColumnSizeVo item : items) {
            if (item != null) {
                submittedItems.add(item);
            }
        }
        if (submittedItems.isEmpty() && !items.isEmpty()) {
            // 名义上提交了元素、实际全是 null，等同于没提交内容；按空数组处理会静默清空整页。
            throw new BusinessException("items 不能为空，清空请显式传空数组");
        }
        if (submittedItems.size() > MAX_COLUMN_COUNT) {
            throw new BusinessException("一次最多保存 " + MAX_COLUMN_COUNT + " 列宽度");
        }

        List<SColumnSizeEntity> rowsToInsert = new ArrayList<>();
        for (int submittedIndex = 0; submittedIndex < submittedItems.size(); submittedIndex++) {
            SColumnSizeVo item = submittedItems.get(submittedIndex);
            // 列顺序按提交顺序数，与请求里的位置一致，便于前端对照定位
            int columnPosition = submittedIndex + 1;
            Integer width = item.getReal_width();
            if (width == null || width < MIN_COLUMN_WIDTH || width > MAX_COLUMN_WIDTH) {
                throw new BusinessException("第 " + columnPosition + " 列宽度必须在 " + MIN_COLUMN_WIDTH
                    + " 到 " + MAX_COLUMN_WIDTH + " 之间");
            }
            String columnProperty = trimToNull(item.getColumn_property());
            String columnLabel = trimToNull(item.getColumn_label());
            if (columnProperty == null && columnLabel == null) {
                throw new BusinessException("第 " + columnPosition + " 列缺少字段标识与列名");
            }
            // 只写实体：type 不赋值即为空，min_width 与 real_width 同值，弹窗里的宽度既是显示宽度也是最小宽度
            SColumnSizeEntity row = new SColumnSizeEntity();
            row.setPage_code(pageCode);
            row.setStaff_id(staffId);
            row.setColumn_property(columnProperty);
            row.setColumn_label(columnLabel);
            row.setColumn_index(item.getColumn_index());
            row.setMin_width(width);
            row.setReal_width(width);
            rowsToInsert.add(row);
        }
        long startedAt = System.currentTimeMillis();
        try {
            int deletedCount = mapper.delete(new LambdaQueryWrapper<SColumnSizeEntity>()
                .eq(SColumnSizeEntity::getPage_code, pageCode)
                .eq(SColumnSizeEntity::getStaff_id, staffId));
            log.info("列宽保存：删除旧宽度 page_code={}, staff_id={}, 删除条数={}",
                pageCode, staffId, deletedCount);

            if (!rowsToInsert.isEmpty()) {
                boolean saved = saveBatch(rowsToInsert, SAVE_BATCH_SIZE);
                if (!saved) {
                    // 返回 false 说明这一批没写进去，不能当成功返回，否则前端提示成功、库里却没有宽度
                    log.warn("列宽保存没有生效：page_code={}, staff_id={}, 列数={}",
                        pageCode, staffId, rowsToInsert.size());
                    clearColumnSizeCache();
                    throw new BusinessException("列宽保存失败");
                }
            }
            log.info("列宽保存成功：page_code={}, staff_id={}, 列数={}, 耗时={}ms",
                pageCode, staffId, rowsToInsert.size(), System.currentTimeMillis() - startedAt);
            return UpdateResultUtil.OK(true);
        } catch (BusinessException e) {
            // saveBatch 返回 false 的分支已经清过缓存，原样抛出，不再包一层
            throw e;
        } catch (RuntimeException e) {
            // 上游原因只写日志：异常对象放在最后一个参数，日志里才会带出真实堆栈。
            log.warn("列宽保存失败：page_code={}, staff_id={}, 列数={}",
                pageCode, staffId, rowsToInsert.size(), e);
            // 事务回滚时注解上的清理不保证执行，这里整区再清一次，避免保存失败后仍读到旧宽度。
            clearColumnSizeCache();
            // 返回给前端的文案固定，不把库名、SQL 之类的内部信息透出去。
            // 原始异常挂在 cause 上，上层排查时还能拿到根因。
            throw new BusinessException("列宽保存失败", e);
        }
    }

    /**
     * 清空本页本员工的全部列宽记录，并清掉这一页的列宽缓存。
     *
     * @param searchCondition 页面编号与员工号
     */
    @CacheEvict(value = SystemConstants.CACHE_PC.CACHE_COLUMNS_TYPE, 
                key = "T(com.xinyirun.scm.common.utils.datasource.DataSourceHelper).getCurrentDataSourceName() + '::' + #searchCondition.cache_key")
    @Transactional(rollbackFor = Exception.class)
    @Override
    public DeleteResultAo<Boolean> deleteColumnsSize(SColumnSizeVo searchCondition) {
        // 与查询、保存用同一个去空白后的页面编号，否则缓存清了、库里却没删
        searchCondition.setPage_code(trimToNull(searchCondition.getPage_code()));
        int deletedCount = mapper.delete(new LambdaQueryWrapper<SColumnSizeEntity>()
            .eq(SColumnSizeEntity::getPage_code, searchCondition.getPage_code())
            .eq(SColumnSizeEntity::getStaff_id, searchCondition.getStaff_id()));
        log.info("列宽清空：page_code={}, staff_id={}, 删除条数={}",
            searchCondition.getPage_code(), searchCondition.getStaff_id(), deletedCount);

        return DeleteResultUtil.OK(true);
    }

    /**
     * 清掉列宽缓存整区。
     *
     * <p>缓存里只放列宽这类小数据，整区清理的代价可以接受，也不依赖缓存键是否拼对。
     * 清理本身出错只记日志，不掩盖导致保存失败的原始异常。
     */
    private void clearColumnSizeCache() {
        if (cacheManager == null) {
            log.warn("列宽缓存清理跳过：没有可用的缓存管理器");
            return;
        }
        try {
            Cache cache = cacheManager.getCache(SystemConstants.CACHE_PC.CACHE_COLUMNS_TYPE);
            if (cache == null) {
                log.warn("列宽缓存清理跳过：缓存区不存在");
                return;
            }
            cache.clear();
        } catch (RuntimeException e) {
            log.warn("列宽缓存清理失败：{}", e.getMessage());
        }
    }

    /**
     * 去掉首尾空白，空串与纯空白都当作没有值。
     */
    private String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
