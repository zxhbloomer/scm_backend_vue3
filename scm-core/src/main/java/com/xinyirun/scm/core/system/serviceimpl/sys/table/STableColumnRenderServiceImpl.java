package com.xinyirun.scm.core.system.serviceimpl.sys.table;

import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import com.xinyirun.scm.bean.entity.sys.table.STableColumnRenderEntity;
import com.xinyirun.scm.bean.system.vo.sys.table.STableColumnRenderVo;
import com.xinyirun.scm.bean.utils.security.SecurityUtil;
import com.xinyirun.scm.core.system.mapper.sys.table.STableColumnRenderMapper;
import com.xinyirun.scm.core.system.service.sys.table.ISTableColumnRenderService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 表格自定义列编排服务实现。
 *
 * <p>写入按列名比对现值做差异处理：已有行带版本号更新，没有行新增；
 * 不再存在的列由调用方在保存后统一清理。
 *
 * <p>编排按人保存，员工ID一律取登录态，不接受调用方传入。
 */
@Service
public class STableColumnRenderServiceImpl
        extends ServiceImpl<STableColumnRenderMapper, STableColumnRenderEntity>
        implements ISTableColumnRenderService {

    @Autowired
    private STableColumnRenderMapper mapper;

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void savePanels(String tableCode, Map<String, String> panelByName) {
        savePanels(tableCode, panelByName, null);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void savePanels(String tableCode, Map<String, String> panelByName, Map<String, Integer> dbversionByName) {
        savePanels(currentStaffId(), tableCode, panelByName, dbversionByName);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void savePanels(Long staffId, String tableCode, Map<String, String> panelByName, Map<String, Integer> dbversionByName) {
        if (staffId == null) {
            throw new RuntimeException("未取到当前员工身份，请重新登录后再试");
        }
        if (tableCode == null || tableCode.isEmpty() || panelByName == null || panelByName.isEmpty()) {
            return;
        }

        Map<String, STableColumnRenderVo> existingByName = new HashMap<>();
        List<STableColumnRenderVo> existing = mapper.selectByTableCode(tableCode, staffId);
        if (existing != null) {
            for (STableColumnRenderVo row : existing) {
                existingByName.put(row.getColumn_name(), row);
            }
        }

        for (Map.Entry<String, String> entry : panelByName.entrySet()) {
            String columnName = entry.getKey();
            String panelJson = entry.getValue();
            if (columnName == null || columnName.isEmpty() || panelJson == null) {
                continue;
            }

            STableColumnRenderVo current = existingByName.get(columnName);
            if (current == null) {
                mapper.insertPanel(tableCode, columnName, panelJson, staffId);
                continue;
            }

            // 优先用前端读出的那个版本：没带版本的列退化成库里现值，也就只在读改之间抢先时才判冲突
            Integer expected = dbversionByName == null ? null : dbversionByName.get(columnName);
            if (expected == null) {
                expected = current.getDbversion();
            }
            // 带版本号按表格编码加列名更新：期间被他人改过时影响行数为 0，整个保存事务回滚
            int affected = mapper.updatePanel(tableCode, columnName, panelJson, expected, staffId);
            if (affected == 0) {
                throw new RuntimeException("列配置已被他人修改，请刷新页面后重试");
            }
        }
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void removeUnused(String tableCode, List<String> keepNames) {
        removeUnused(currentStaffId(), tableCode, keepNames);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void removeUnused(Long staffId, String tableCode, List<String> keepNames) {
        if (staffId == null) {
            throw new RuntimeException("未取到当前员工身份，请重新登录后再试");
        }
        if (tableCode == null || tableCode.isEmpty()) {
            return;
        }

        List<STableColumnRenderVo> existing = mapper.selectByTableCode(tableCode, staffId);
        if (existing == null || existing.isEmpty()) {
            return;
        }

        List<String> keep = keepNames == null ? new ArrayList<>() : keepNames;
        List<String> remove = new ArrayList<>();
        for (STableColumnRenderVo row : existing) {
            if (!keep.contains(row.getColumn_name())) {
                remove.add(row.getColumn_name());
            }
        }
        if (remove.isEmpty()) {
            return;
        }
        mapper.deleteByColumnNames(tableCode, remove, staffId);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void deleteByTableCode(String tableCode) {
        Long staffId = currentStaffId();
        if (tableCode == null || tableCode.isEmpty()) {
            return;
        }
        mapper.deleteByTableCode(tableCode, staffId);
    }

    /**
     * 取登录态里的员工ID。
     *
     * <p>编排按人隔离，取不到员工身份就没有可读写的范围，直接中断本次操作。
     *
     * @returns 当前登录员工的员工ID
     */
    private Long currentStaffId() {
        Long staffId = SecurityUtil.getStaff_id();
        if (staffId == null) {
            throw new RuntimeException("未取到当前员工身份，请重新登录后再试");
        }
        return staffId;
    }
}
