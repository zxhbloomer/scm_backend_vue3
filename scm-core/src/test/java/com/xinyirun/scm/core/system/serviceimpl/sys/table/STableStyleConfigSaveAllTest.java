package com.xinyirun.scm.core.system.serviceimpl.sys.table;

import com.xinyirun.scm.bean.entity.sys.table.STableStyleConfigEntity;
import com.xinyirun.scm.bean.system.vo.sys.table.STableConfigSaveAllVo;
import com.xinyirun.scm.bean.system.vo.sys.table.STableColumnConfigVo;
import com.xinyirun.scm.bean.system.vo.sys.table.STableStyleConfigVo;
import com.xinyirun.scm.bean.utils.security.SecurityUtil;
import com.xinyirun.scm.common.exception.system.BusinessException;
import com.xinyirun.scm.core.system.mapper.sys.pages.SPagesMapper;
import com.xinyirun.scm.core.system.mapper.sys.table.STableStyleConfigMapper;
import com.xinyirun.scm.core.system.service.sys.table.ISTableColumnConfigService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.MockedStatic;

import java.lang.reflect.Field;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/**
 * 一次保存外观、列、预设与页面默认：哪项传了写哪项，空项不动；
 * 个人库（预设正文）与外观共读一行、共写一行，只发生一次 updateById。
 */
class STableStyleConfigSaveAllTest {

    private static final String COL_IDX = "{\"name\":\"#\",\"pin\":\"\",\"order\":0,\"show\":true}";

    /** 三套系统预设各带一条序号列，无自定义预设 */
    private static final String PRESET_JSON = "{\"schemaVersion\":1,"
        + "\"overrides\":{"
        + "\"modern\":{\"columns\":[" + COL_IDX + "]},"
        + "\"erp\":{\"columns\":[" + COL_IDX + "]},"
        + "\"dense\":{\"columns\":[" + COL_IDX + "]}},"
        + "\"custom\":[]}";

    /** 页面默认三套，恰好 dense 一条默认 */
    private static final String PAGE_DEFAULT_JSON = "{\"schemaVersion\":1,\"defaults\":["
        + "{\"code\":\"modern\",\"name\":\"现代\",\"type\":1,\"isDefault\":false,\"style\":{"
        + "\"header\":{},\"cell\":{},\"row\":{},\"border\":{},\"fixed\":{},\"glass\":{},\"pager\":{}}},"
        + "{\"code\":\"erp\",\"name\":\"经典\",\"type\":1,\"isDefault\":false,\"style\":{"
        + "\"header\":{},\"cell\":{},\"row\":{},\"border\":{},\"fixed\":{},\"glass\":{},\"pager\":{}}},"
        + "{\"code\":\"dense\",\"name\":\"高密\",\"type\":1,\"isDefault\":true,\"style\":{"
        + "\"header\":{},\"cell\":{},\"row\":{},\"border\":{},\"fixed\":{},\"glass\":{},\"pager\":{}}}]}";

    private static final String OLD_STYLE = "{\"schemaVersion\":1,\"color\":\"#abc\"}";
    private static final String NEW_STYLE = "{\"schemaVersion\":1,\"color\":\"#000\"}";

    private STableStyleConfigMapper mapper;
    private SPagesMapper sPagesMapper;
    private ISTableColumnConfigService columnService;
    private STableStyleConfigServiceImpl service;
    private MockedStatic<SecurityUtil> security;

    @BeforeEach
    void setUp() throws Exception {
        mapper = mock(STableStyleConfigMapper.class);
        sPagesMapper = mock(SPagesMapper.class);
        columnService = mock(ISTableColumnConfigService.class);
        service = new STableStyleConfigServiceImpl();
        Field f = STableStyleConfigServiceImpl.class.getDeclaredField("sTableStyleConfigMapper");
        f.setAccessible(true);
        f.set(service, mapper);
        Field pf = STableStyleConfigServiceImpl.class.getDeclaredField("sPagesMapper");
        pf.setAccessible(true);
        pf.set(service, sPagesMapper);
        Field cf = STableStyleConfigServiceImpl.class.getDeclaredField("iSTableColumnConfigService");
        cf.setAccessible(true);
        cf.set(service, columnService);
        security = mockStatic(SecurityUtil.class);
        security.when(SecurityUtil::getStaff_id).thenReturn(9L);
        when(sPagesMapper.selectTableSettingJsonByCode(anyString())).thenReturn(null);
    }

    @AfterEach
    void tearDown() {
        security.close();
    }

    private STableConfigSaveAllVo saveAllVo() {
        return new STableConfigSaveAllVo().setPage_code("dicttype_list");
    }

    private static List<STableColumnConfigVo> columns() {
        STableColumnConfigVo col = new STableColumnConfigVo();
        col.setName("order_no");
        col.setPin("left");
        col.setSort(1);
        col.setIs_enable(true);
        col.setPage_code("dicttype_list");
        return List.of(col);
    }

    private void existingRow() {
        STableStyleConfigVo existing = new STableStyleConfigVo().setId(5).setStyle_json(OLD_STYLE);
        STableStyleConfigEntity row = new STableStyleConfigEntity().setId(5)
                .setStyle_json(OLD_STYLE).setPage_code("dicttype_list").setStaff_id(9L);
        when(mapper.selectByPageCodeAndStaff("dicttype_list", 9L)).thenReturn(existing);
        when(mapper.selectById(5)).thenReturn(row);
    }

    @Test
    void 三路都传时页面默认列与外观都写且个人库外观只写一次() {
        existingRow();
        when(sPagesMapper.updateTableSettingJsonIfBlank(eq("dicttype_list"), anyString())).thenReturn(1);

        STableConfigSaveAllVo vo = saveAllVo().setStyle_json(NEW_STYLE)
                .setColumns(columns()).setPreset_json(PRESET_JSON).setPage_default_json(PAGE_DEFAULT_JSON);
        service.saveAll(vo);

        // 顺序：页面默认 → 个人库读 → 列 → 外观写；个人库与外观共用一次 updateById
        InOrder order = inOrder(sPagesMapper, mapper, columnService);
        order.verify(sPagesMapper).updateTableSettingJsonIfBlank(eq("dicttype_list"), anyString());
        order.verify(mapper).selectByPageCodeAndStaff(eq("dicttype_list"), eq(9L));
        order.verify(columnService).saveListAndReturn(anyList());
        order.verify(mapper).updateById(any(STableStyleConfigEntity.class));

        verify(mapper, times(1)).updateById(any(STableStyleConfigEntity.class));
        ArgumentCaptor<STableStyleConfigEntity> captor = ArgumentCaptor.forClass(STableStyleConfigEntity.class);
        verify(mapper).updateById(captor.capture());
        assertEquals(NEW_STYLE, captor.getValue().getStyle_json(), "外观应写成本次传入的样式");
        assertTrue(captor.getValue().getPreset_json().contains("modern"), "个人库应写成本次传入的预设");
    }

    @Test
    void 只传列与预设时外观原值不动() {
        existingRow();

        STableConfigSaveAllVo vo = saveAllVo().setColumns(columns()).setPreset_json(PRESET_JSON);
        service.saveAll(vo);

        ArgumentCaptor<STableStyleConfigEntity> captor = ArgumentCaptor.forClass(STableStyleConfigEntity.class);
        verify(mapper, times(1)).updateById(captor.capture());
        assertEquals(OLD_STYLE, captor.getValue().getStyle_json(), "没传样式时外观原值不能被覆盖");
        assertTrue(captor.getValue().getPreset_json().contains("modern"));
        verify(columnService, times(1)).saveListAndReturn(anyList());
    }

    @Test
    void 只传外观时列服务不被调用() {
        existingRow();

        service.saveAll(saveAllVo().setStyle_json(NEW_STYLE));

        verify(columnService, never()).saveListAndReturn(anyList());
        ArgumentCaptor<STableStyleConfigEntity> captor = ArgumentCaptor.forClass(STableStyleConfigEntity.class);
        verify(mapper, times(1)).updateById(captor.capture());
        assertEquals(NEW_STYLE, captor.getValue().getStyle_json());
    }

    @Test
    void 列服务抛异常时异常上抛且外观不写() {
        existingRow();
        doThrow(new RuntimeException("列保存失败")).when(columnService).saveListAndReturn(anyList());

        STableConfigSaveAllVo vo = saveAllVo().setColumns(columns()).setStyle_json(NEW_STYLE);
        assertThrows(RuntimeException.class, () -> service.saveAll(vo));

        verify(mapper, never()).updateById(any(STableStyleConfigEntity.class));
        verify(mapper, never()).insert(any(STableStyleConfigEntity.class));
    }

    @Test
    void 预设正文不合法时在任何一路写之前失败() {
        existingRow();

        STableConfigSaveAllVo vo = saveAllVo().setColumns(columns()).setStyle_json(NEW_STYLE)
                .setPreset_json("不是合法 JSON");
        BusinessException ex = assertThrows(BusinessException.class, () -> service.saveAll(vo));
        assertTrue(ex.getMessage().contains("预设方案格式不正确"));

        verify(columnService, never()).saveListAndReturn(anyList());
        verify(sPagesMapper, never()).updateTableSettingJsonIfBlank(anyString(), anyString());
        verify(mapper, never()).updateById(any(STableStyleConfigEntity.class));
        verify(mapper, never()).insert(any(STableStyleConfigEntity.class));
    }

    @Test
    void 传非法外观时在任何一路写之前失败() {
        existingRow();

        STableConfigSaveAllVo vo = saveAllVo().setColumns(columns()).setPreset_json(PRESET_JSON)
                .setStyle_json("不是合法 JSON");
        BusinessException ex = assertThrows(BusinessException.class, () -> service.saveAll(vo));
        assertTrue(ex.getMessage().contains("表格外观配置格式不正确"));

        verify(sPagesMapper, never()).updateTableSettingJsonIfBlank(anyString(), anyString());
        verify(mapper, never()).updateById(any(STableStyleConfigEntity.class));
        verify(mapper, never()).insert(any(STableStyleConfigEntity.class));
        verify(columnService, never()).saveListAndReturn(anyList());
    }

    @Test
    void 传超16KB外观时在任何一路写之前失败() {
        existingRow();

        String big = "{\"schemaVersion\":1,\"padding\":\"" + "x".repeat(20000) + "\"}";
        STableConfigSaveAllVo vo = saveAllVo().setColumns(columns()).setPreset_json(PRESET_JSON)
                .setStyle_json(big);
        BusinessException ex = assertThrows(BusinessException.class, () -> service.saveAll(vo));
        assertTrue(ex.getMessage().contains("表格外观配置过大"));

        verify(sPagesMapper, never()).updateTableSettingJsonIfBlank(anyString(), anyString());
        verify(mapper, never()).updateById(any(STableStyleConfigEntity.class));
        verify(mapper, never()).insert(any(STableStyleConfigEntity.class));
        verify(columnService, never()).saveListAndReturn(anyList());
    }
}
