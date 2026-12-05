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
import org.mockito.MockedStatic;

import java.lang.reflect.Field;
import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/**
 * 取预设是纯读：页面默认读 s_pages，个人库读 s_table_style_config，
 * 两份都不写库、不补缺、不查列。合并交给前端，服务端只搬运。
 */
class STableStyleConfigGetPresetTest {

    private STableStyleConfigMapper mapper;
    private SPagesMapper sPagesMapper;
    private STableStyleConfigServiceImpl service;
    private MockedStatic<SecurityUtil> security;

    @BeforeEach
    void setUp() throws Exception {
        mapper = mock(STableStyleConfigMapper.class);
        sPagesMapper = mock(SPagesMapper.class);
        service = new STableStyleConfigServiceImpl();
        Field field = STableStyleConfigServiceImpl.class.getDeclaredField("sTableStyleConfigMapper");
        field.setAccessible(true);
        field.set(service, mapper);
        Field pagesField = STableStyleConfigServiceImpl.class.getDeclaredField("sPagesMapper");
        pagesField.setAccessible(true);
        pagesField.set(service, sPagesMapper);
        security = mockStatic(SecurityUtil.class);
    }

    @AfterEach
    void tearDown() {
        security.close();
    }

    @Test
    void 两份都为空时不写库() {
        security.when(SecurityUtil::getStaff_id).thenReturn(9L);
        when(sPagesMapper.selectTableSettingJsonByCode("dicttype_list")).thenReturn(null);
        when(mapper.selectByPageCodeAndStaff("dicttype_list", 9L)).thenReturn(null);

        STableStylePresetVo result = service.getPreset(new STableStylePresetVo().setPage_code("dicttype_list"));

        assertFalse(result.getInitialized());
        assertNull(result.getPage_default_json());
        assertNull(result.getPreset_json());
        verify(mapper, never()).insert(any(STableStyleConfigEntity.class));
        verify(mapper, never()).updateById(any(STableStyleConfigEntity.class));
    }

    @Test
    void 页面默认已有个人库没有时返回已有页面默认() {
        security.when(SecurityUtil::getStaff_id).thenReturn(9L);
        when(sPagesMapper.selectTableSettingJsonByCode("dicttype_list")).thenReturn("{\"schemaVersion\":1,\"defaults\":[]}");
        when(mapper.selectByPageCodeAndStaff("dicttype_list", 9L)).thenReturn(null);

        STableStylePresetVo result = service.getPreset(new STableStylePresetVo().setPage_code("dicttype_list"));

        assertEquals("{\"schemaVersion\":1,\"defaults\":[]}", result.getPage_default_json());
        assertTrue(result.getInitialized());
        assertNull(result.getPreset_json());
    }

    @Test
    void 两份都有时原样返回不合并() {
        security.when(SecurityUtil::getStaff_id).thenReturn(9L);
        when(sPagesMapper.selectTableSettingJsonByCode("dicttype_list")).thenReturn("{\"schemaVersion\":1,\"defaults\":[]}");
        LocalDateTime uTime = LocalDateTime.of(2026, 12, 5, 10, 0, 0);
        STableStyleConfigVo existing = new STableStyleConfigVo().setId(3).setPreset_json("{\"schemaVersion\":1,\"overrides\":{}}").setU_time(uTime);
        when(mapper.selectByPageCodeAndStaff("dicttype_list", 9L)).thenReturn(existing);

        STableStylePresetVo result = service.getPreset(new STableStylePresetVo().setPage_code("dicttype_list"));

        assertEquals("{\"schemaVersion\":1,\"overrides\":{}}", result.getPreset_json(), "个人库原样返回，不做合并");
        assertEquals("{\"schemaVersion\":1,\"defaults\":[]}", result.getPage_default_json());
        assertEquals(uTime, result.getU_time());
    }

    @Test
    void 未登录时抛异常() {
        security.when(SecurityUtil::getStaff_id).thenReturn(null);

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.getPreset(new STableStylePresetVo().setPage_code("dicttype_list")));
        assertTrue(ex.getMessage().contains("当前登录信息缺失"));
    }

    @Test
    void 页面标识超长时抛异常() {
        security.when(SecurityUtil::getStaff_id).thenReturn(9L);
        String longCode = "a".repeat(65);

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.getPreset(new STableStylePresetVo().setPage_code(longCode)));
        assertTrue(ex.getMessage().contains("页面标识过长"));
    }
}