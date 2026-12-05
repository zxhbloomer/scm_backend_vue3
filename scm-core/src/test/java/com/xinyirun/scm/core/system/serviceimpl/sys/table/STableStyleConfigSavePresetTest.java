package com.xinyirun.scm.core.system.serviceimpl.sys.table;

import com.xinyirun.scm.bean.entity.sys.table.STableStyleConfigEntity;
import com.xinyirun.scm.bean.system.vo.sys.table.STableStyleConfigVo;
import com.xinyirun.scm.bean.system.vo.sys.table.STableStylePresetVo;
import com.xinyirun.scm.bean.utils.security.SecurityUtil;
import com.xinyirun.scm.common.exception.system.BusinessException;
import com.xinyirun.scm.core.system.mapper.sys.pages.SPagesMapper;
import com.xinyirun.scm.core.system.mapper.sys.table.STableStyleConfigMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;
import org.springframework.dao.DuplicateKeyException;

import java.lang.reflect.Field;
import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/**
 * 保存预设：先校验预设正文与页面默认，都过了才写个人库；页面默认只在列空时写一次。
 */
class STableStyleConfigSavePresetTest {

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

    private STableStyleConfigMapper mapper;
    private SPagesMapper sPagesMapper;
    private STableStyleConfigServiceImpl service;
    private MockedStatic<SecurityUtil> security;

    @BeforeEach
    void setUp() throws Exception {
        mapper = mock(STableStyleConfigMapper.class);
        sPagesMapper = mock(SPagesMapper.class);
        service = new STableStyleConfigServiceImpl();
        Field f = STableStyleConfigServiceImpl.class.getDeclaredField("sTableStyleConfigMapper");
        f.setAccessible(true);
        f.set(service, mapper);
        Field pf = STableStyleConfigServiceImpl.class.getDeclaredField("sPagesMapper");
        pf.setAccessible(true);
        pf.set(service, sPagesMapper);
        security = mockStatic(SecurityUtil.class);
        security.when(SecurityUtil::getStaff_id).thenReturn(9L);
        when(sPagesMapper.selectTableSettingJsonByCode(anyString())).thenReturn(null);
    }

    @AfterEach
    void tearDown() {
        security.close();
    }

    private STableStylePresetVo presetVo(String presetJson, String pageDefaultJson) {
        return new STableStylePresetVo().setPage_code("dicttype_list")
                .setPreset_json(presetJson).setPage_default_json(pageDefaultJson);
    }

    @Test
    void 只改预设正文时外观原值不动() {
        STableStyleConfigVo existing = new STableStyleConfigVo().setId(5).setStyle_json("{\"schemaVersion\":1,\"color\":\"#000\"}");
        STableStyleConfigEntity row = new STableStyleConfigEntity().setId(5)
                .setStyle_json("{\"schemaVersion\":1,\"color\":\"#000\"}").setPage_code("dicttype_list").setStaff_id(9L);
        when(mapper.selectByPageCodeAndStaff("dicttype_list", 9L)).thenReturn(existing);
        when(mapper.selectById(5)).thenReturn(row);

        service.savePreset(presetVo(PRESET_JSON, null));

        ArgumentCaptor<STableStyleConfigEntity> captor = ArgumentCaptor.forClass(STableStyleConfigEntity.class);
        verify(mapper).updateById(captor.capture());
        assertEquals("{\"schemaVersion\":1,\"color\":\"#000\"}", captor.getValue().getStyle_json(), "外观正文不能被预设保存覆盖");
        assertTrue(captor.getValue().getPreset_json().contains("modern"));
    }

    @Test
    void 无行首次保存时补外观初值和版本号() {
        when(mapper.selectByPageCodeAndStaff("dicttype_list", 9L)).thenReturn(null);

        service.savePreset(presetVo(PRESET_JSON, null));

        ArgumentCaptor<STableStyleConfigEntity> captor = ArgumentCaptor.forClass(STableStyleConfigEntity.class);
        verify(mapper).insert(captor.capture());
        assertEquals("{\"schemaVersion\":1}", captor.getValue().getStyle_json());
        assertEquals(1, captor.getValue().getDbversion());
    }

    @Test
    void 撞唯一键后回读整行更新不抛异常() {
        when(mapper.selectByPageCodeAndStaff("dicttype_list", 9L)).thenReturn(null);
        doThrow(new DuplicateKeyException("唯一键冲突")).when(mapper).insert(any(STableStyleConfigEntity.class));
        STableStyleConfigVo conflicted = new STableStyleConfigVo().setId(7);
        STableStyleConfigEntity row = new STableStyleConfigEntity().setId(7).setPage_code("dicttype_list").setStaff_id(9L);
        when(mapper.selectByPageCodeAndStaff("dicttype_list", 9L)).thenReturn(null, conflicted);
        when(mapper.selectById(7)).thenReturn(row);

        assertDoesNotThrow(() -> service.savePreset(presetVo(PRESET_JSON, null)));
        verify(mapper, times(1)).updateById(any(STableStyleConfigEntity.class));
    }

    @Test
    void overrides少一键时拒绝() {
        String bad = "{\"schemaVersion\":1,\"overrides\":{\"modern\":{\"columns\":[" + COL_IDX + "]},\"erp\":{\"columns\":[" + COL_IDX + "]}},\"custom\":[]}";
        BusinessException ex = assertThrows(BusinessException.class, () -> service.savePreset(presetVo(bad, null)));
        assertTrue(ex.getMessage().contains("预设方案格式不正确"));
    }

    @Test
    void 自定义预设超过六套时拒绝() {
        StringBuilder custom = new StringBuilder();
        for (int i = 1; i <= 7; i++) {
            if (i > 1) custom.append(",");
            custom.append("{\"type\":2,\"code\":\"c").append(i).append("\",\"name\":\"自定义").append(i)
                    .append("\",\"columns\":[],\"style\":{}}");
        }
        String bad = "{\"schemaVersion\":1,\"overrides\":{\"modern\":{\"columns\":[" + COL_IDX + "]},\"erp\":{\"columns\":[" + COL_IDX + "]},\"dense\":{\"columns\":[" + COL_IDX + "]}},\"custom\":[" + custom + "]}";
        BusinessException ex = assertThrows(BusinessException.class, () -> service.savePreset(presetVo(bad, null)));
        assertTrue(ex.getMessage().contains("自定义预设最多 6 套"));
    }

    @Test
    void 列固定值非法时拒绝() {
        String bad = "{\"schemaVersion\":1,\"overrides\":{\"modern\":{\"columns\":[{\"name\":\"#\",\"pin\":\"foo\",\"order\":0,\"show\":true}]},\"erp\":{\"columns\":[" + COL_IDX + "]},\"dense\":{\"columns\":[" + COL_IDX + "]}},\"custom\":[]}";
        BusinessException ex = assertThrows(BusinessException.class, () -> service.savePreset(presetVo(bad, null)));
        assertTrue(ex.getMessage().contains("预设方案格式不正确"));
    }

    @Test
    void 序号列出现两条时拒绝() {
        String two = "{\"name\":\"#\",\"pin\":\"\",\"order\":0,\"show\":true},{\"name\":\"#\",\"pin\":\"\",\"order\":1,\"show\":true}";
        String bad = "{\"schemaVersion\":1,\"overrides\":{\"modern\":{\"columns\":[" + two + "]},\"erp\":{\"columns\":[" + COL_IDX + "]},\"dense\":{\"columns\":[" + COL_IDX + "]}},\"custom\":[]}";
        BusinessException ex = assertThrows(BusinessException.class, () -> service.savePreset(presetVo(bad, null)));
        assertTrue(ex.getMessage().contains("预设方案格式不正确"));
    }

    @Test
    void 页面默认为空时条件写入一次并返回写入值() {
        when(sPagesMapper.selectTableSettingJsonByCode("dicttype_list")).thenReturn(null);
        when(sPagesMapper.updateTableSettingJsonIfBlank(eq("dicttype_list"), anyString())).thenReturn(1);

        STableStylePresetVo result = service.savePreset(presetVo(PRESET_JSON, PAGE_DEFAULT_JSON));

        ArgumentCaptor<String> captor = ArgumentCaptor.forClass(String.class);
        verify(sPagesMapper, times(1)).updateTableSettingJsonIfBlank(eq("dicttype_list"), captor.capture());
        assertEquals(captor.getValue(), result.getPage_default_json());
        assertTrue(result.getInitialized());
    }

    @Test
    void 页面默认已有时不覆盖返回库中旧值() {
        String old = "{\"schemaVersion\":1,\"defaults\":[]}";
        when(sPagesMapper.selectTableSettingJsonByCode("dicttype_list")).thenReturn(old);
        when(sPagesMapper.updateTableSettingJsonIfBlank(anyString(), anyString())).thenReturn(0);

        STableStylePresetVo result = service.savePreset(presetVo(PRESET_JSON, PAGE_DEFAULT_JSON));

        assertEquals(old, result.getPage_default_json());
        verify(sPagesMapper, times(1)).updateTableSettingJsonIfBlank(anyString(), anyString());
    }

    @Test
    void 页面默认结构不合规时拒绝且不写个人库() {
        String bad = "{\"schemaVersion\":1,\"defaults\":[{\"code\":\"modern\",\"name\":\"现代\",\"type\":1,\"isDefault\":true,\"style\":{}},{\"code\":\"erp\",\"name\":\"经典\",\"type\":1,\"isDefault\":false,\"style\":{}}]}";
        BusinessException ex = assertThrows(BusinessException.class, () -> service.savePreset(presetVo(PRESET_JSON, bad)));
        assertTrue(ex.getMessage().contains("页面默认预设格式不正确"));
        verify(mapper, never()).updateById(any(STableStyleConfigEntity.class));
        verify(mapper, never()).insert(any(STableStyleConfigEntity.class));
    }

    @Test
    void 预设正文超过256KB按字节拒绝() {
        String big = "{\"schemaVersion\":1,\"overrides\":{\"modern\":{\"columns\":[" + COL_IDX + "]},\"erp\":{\"columns\":[" + COL_IDX + "]},\"dense\":{\"columns\":[" + COL_IDX + "]}},\"custom\":[],\"padding\":\""
            + "预".repeat(90000) + "\"}";
        BusinessException ex = assertThrows(BusinessException.class, () -> service.savePreset(presetVo(big, null)));
        assertTrue(ex.getMessage().contains("预设方案过大"));
    }

    @Test
    void 预设字段类型不符时转固定文案拒绝() {
        String bad = "{\"schemaVersion\":1,\"overrides\":\"不是对象\",\"custom\":[]}";
        BusinessException ex = assertThrows(BusinessException.class, () -> service.savePreset(presetVo(bad, null)));
        assertTrue(ex.getMessage().contains("预设方案格式不正确"));
    }
}