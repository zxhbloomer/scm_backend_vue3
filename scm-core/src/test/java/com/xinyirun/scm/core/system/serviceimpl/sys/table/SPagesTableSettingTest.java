package com.xinyirun.scm.core.system.serviceimpl.sys.table;

import com.xinyirun.scm.core.system.mapper.sys.pages.SPagesMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.lang.reflect.Method;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.Mockito.*;

/**
 * 页面默认只写一次：列空时才写，已经有值就不动。
 * 走的是 s_pages.table_setting_json，与个人库（s_table_style_config.preset_json）是两份数据。
 */
class SPagesTableSettingTest {

    private SPagesMapper sPagesMapper;
    private STableStyleConfigServiceImpl service;

    @BeforeEach
    void setUp() throws Exception {
        sPagesMapper = mock(SPagesMapper.class);
        service = new STableStyleConfigServiceImpl();
        Field field = STableStyleConfigServiceImpl.class.getDeclaredField("sPagesMapper");
        field.setAccessible(true);
        field.set(service, sPagesMapper);
    }

    private String readPageDefault(String code) throws Exception {
        Method m = STableStyleConfigServiceImpl.class.getDeclaredMethod("readPageDefault", String.class);
        m.setAccessible(true);
        return (String) m.invoke(service, code);
    }

    private String writePageDefaultOnce(String code, String json) throws Exception {
        Method m = STableStyleConfigServiceImpl.class.getDeclaredMethod("writePageDefaultOnce", String.class, String.class);
        m.setAccessible(true);
        return (String) m.invoke(service, code, json);
    }

    @Test
    void 空列首次写返回传入的页面默认() throws Exception {
        when(sPagesMapper.selectTableSettingJsonByCode("dicttype_list")).thenReturn(null);
        when(sPagesMapper.updateTableSettingJsonIfBlank(eq("dicttype_list"), eq("{\"schemaVersion\":1}"))).thenReturn(1);

        assertEquals("{\"schemaVersion\":1}", writePageDefaultOnce("dicttype_list", "{\"schemaVersion\":1}"));
    }

    @Test
    void 已有页面默认返回旧值且不再二次更新() throws Exception {
        when(sPagesMapper.selectTableSettingJsonByCode("dicttype_list")).thenReturn("{\"schemaVersion\":1,\"defaults\":[]}");
        when(sPagesMapper.updateTableSettingJsonIfBlank(anyString(), anyString())).thenReturn(0);

        assertEquals("{\"schemaVersion\":1,\"defaults\":[]}", writePageDefaultOnce("dicttype_list", "{\"schemaVersion\":1}"));
        verify(sPagesMapper, times(1)).updateTableSettingJsonIfBlank(anyString(), anyString());
    }

    @Test
    void 页面不存在时返回空且不抛异常() throws Exception {
        when(sPagesMapper.selectTableSettingJsonByCode("ghost_page")).thenReturn(null);
        when(sPagesMapper.updateTableSettingJsonIfBlank(anyString(), anyString())).thenReturn(0);

        assertNull(writePageDefaultOnce("ghost_page", "{\"schemaVersion\":1}"));
    }

    @Test
    void 入参空白时只读不更新() throws Exception {
        when(sPagesMapper.selectTableSettingJsonByCode("dicttype_list")).thenReturn("{\"schemaVersion\":1}");

        assertEquals("{\"schemaVersion\":1}", writePageDefaultOnce("dicttype_list", ""));
        verify(sPagesMapper, never()).updateTableSettingJsonIfBlank(anyString(), anyString());
    }
}