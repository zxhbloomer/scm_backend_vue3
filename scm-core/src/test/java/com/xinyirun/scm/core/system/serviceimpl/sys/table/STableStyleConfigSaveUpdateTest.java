package com.xinyirun.scm.core.system.serviceimpl.sys.table;

import com.xinyirun.scm.bean.entity.sys.table.STableStyleConfigEntity;
import com.xinyirun.scm.bean.system.vo.sys.table.STableStyleConfigVo;
import com.xinyirun.scm.bean.utils.security.SecurityUtil;
import com.xinyirun.scm.core.system.mapper.sys.table.STableStyleConfigMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;

import java.lang.reflect.Field;
import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 覆盖保存外观配置的行为检查。
 *
 * <p>项目全局的 update-strategy 是 ALWAYS，updateById 会把实体里每个字段都写进语句，
 * 所以覆写前必须先取回整行，只覆盖配置与更新信息，页面标识、归属人与创建信息保持原值。
 */
class STableStyleConfigSaveUpdateTest {

    private STableStyleConfigMapper mapper;
    private STableStyleConfigServiceImpl service;
    private MockedStatic<SecurityUtil> security;

    @BeforeEach
    void setUp() throws Exception {
        mapper = mock(STableStyleConfigMapper.class);
        service = new STableStyleConfigServiceImpl();
        Field field = STableStyleConfigServiceImpl.class.getDeclaredField("sTableStyleConfigMapper");
        field.setAccessible(true);
        field.set(service, mapper);
        security = mockStatic(SecurityUtil.class);
        security.when(SecurityUtil::getStaff_id).thenReturn(9L);
        when(mapper.selectByPageCodeAndStaff(eq("dicttype_list"), anyLong()))
                .thenReturn(new STableStyleConfigVo().setId(77).setPage_code("dicttype_list").setStyle_json("{}"));
    }

    @AfterEach
    void tearDown() {
        security.close();
    }

    @Test
    void 二次保存只改配置与更新信息其余列保持原值() {
        LocalDateTime created = LocalDateTime.of(2026, 12, 1, 8, 30);
        when(mapper.selectById(77)).thenReturn(new STableStyleConfigEntity()
                .setId(77)
                .setPage_code("dicttype_list")
                .setStaff_id(9L)
                .setStyle_json("{\"pager\":{\"pageSize\":20}}")
                .setC_time(created)
                .setC_id(5L)
                .setU_time(created)
                .setU_id(5L)
                .setDbversion(1));

        service.save(new STableStyleConfigVo().setPage_code("dicttype_list")
                .setStyle_json("{\"pager\":{\"pageSize\":50}}"));

        ArgumentCaptor<STableStyleConfigEntity> captor = ArgumentCaptor.forClass(STableStyleConfigEntity.class);
        verify(mapper).updateById(captor.capture());
        STableStyleConfigEntity updated = captor.getValue();
        assertEquals(77, updated.getId().intValue());
        assertTrue(updated.getStyle_json().contains("\"pageSize\":50"));
        assertNotNull(updated.getU_time());
        assertEquals(9L, updated.getU_id().longValue());
        // 其余列沿用原值，不会被写空
        assertEquals("dicttype_list", updated.getPage_code());
        assertEquals(9L, updated.getStaff_id().longValue());
        assertEquals(created, updated.getC_time());
        assertEquals(5L, updated.getC_id().longValue());
        assertEquals(1, updated.getDbversion().intValue());
        verify(mapper, never()).insert(any(STableStyleConfigEntity.class));
    }
}
