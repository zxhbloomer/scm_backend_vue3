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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 首次保存外观配置的行为检查。
 *
 * <p>守两件事：新增写全创建与更新信息、版本号固定为 1；六个拒绝场景都在写库之前拦下，
 * 并把中文消息原样交给调用方。
 */
class STableStyleConfigSaveInsertTest {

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
        when(mapper.selectByPageCodeAndStaff(anyString(), anyLong())).thenReturn(null);
    }

    @AfterEach
    void tearDown() {
        security.close();
    }

    private STableStyleConfigVo vo(String pageCode, String json) {
        return new STableStyleConfigVo().setPage_code(pageCode).setStyle_json(json);
    }

    @Test
    void 首次保存写入创建信息且版本号为1() {
        service.save(vo("dicttype_list", "{\"header\":{\"bgColor\":\"#1e40af\"}}"));

        ArgumentCaptor<STableStyleConfigEntity> captor = ArgumentCaptor.forClass(STableStyleConfigEntity.class);
        verify(mapper).insert(captor.capture());
        STableStyleConfigEntity saved = captor.getValue();
        assertEquals("dicttype_list", saved.getPage_code());
        assertEquals(9L, saved.getStaff_id().longValue());
        assertNotNull(saved.getC_time());
        assertEquals(9L, saved.getC_id().longValue());
        assertNotNull(saved.getU_time());
        assertEquals(9L, saved.getU_id().longValue());
        assertEquals(1, saved.getDbversion().intValue());
        assertTrue(saved.getStyle_json().contains("\"schemaVersion\":1"));
        assertTrue(saved.getStyle_json().contains("#1e40af"));
    }

    @Test
    void 页面标识为空时拒绝() {
        RuntimeException error = assertThrows(RuntimeException.class, () -> service.save(vo("  ", "{}")));
        assertEquals("页面标识不能为空，请刷新页面后重试", error.getMessage());
        verify(mapper, never()).insert(any(STableStyleConfigEntity.class));
    }

    @Test
    void 配置为空时拒绝() {
        RuntimeException error = assertThrows(RuntimeException.class, () -> service.save(vo("dicttype_list", "")));
        assertEquals("表格外观配置不能为空", error.getMessage());
    }

    @Test
    void 配置超过十六KB时拒绝() {
        StringBuilder big = new StringBuilder("{\"a\":\"");
        for (int i = 0; i < 17000; i++) {
            big.append("x");
        }
        big.append("\"}");
        RuntimeException error = assertThrows(RuntimeException.class,
                () -> service.save(vo("dicttype_list", big.toString())));
        assertTrue(error.getMessage().startsWith("表格外观配置过大"));
    }

    @Test
    void 配置不是合法JSON时拒绝() {
        RuntimeException error = assertThrows(RuntimeException.class,
                () -> service.save(vo("dicttype_list", "{oops")));
        assertEquals("表格外观配置格式不正确", error.getMessage());
    }

    @Test
    void 并发首次保存撞唯一键时改为覆盖已有行() {
        // 另一个请求刚好抢先插入：本条 insert 撞唯一键，应当转成覆盖，而不是把异常抛给用户
        when(mapper.insert(any(STableStyleConfigEntity.class)))
                .thenThrow(new org.springframework.dao.DuplicateKeyException("uk_page_staff"));
        when(mapper.selectByPageCodeAndStaff("dicttype_list", 9L))
                .thenReturn(new STableStyleConfigVo().setId(21).setPage_code("dicttype_list").setStaff_id(9L));
        when(mapper.selectById(21)).thenReturn(new STableStyleConfigEntity()
                .setId(21).setPage_code("dicttype_list").setStaff_id(9L).setC_id(9L));

        service.save(vo("dicttype_list", "{\"header\":{\"bgColor\":\"#1e40af\"}}"));

        ArgumentCaptor<STableStyleConfigEntity> captor = ArgumentCaptor.forClass(STableStyleConfigEntity.class);
        verify(mapper).updateById(captor.capture());
        STableStyleConfigEntity updated = captor.getValue();
        assertEquals(21, updated.getId().intValue());
        assertEquals("dicttype_list", updated.getPage_code());
        assertEquals(9L, updated.getStaff_id().longValue());
        assertEquals(9L, updated.getU_id().longValue());
        assertTrue(updated.getStyle_json().contains("#1e40af"));
    }

    @Test
    void 登录信息缺失时拒绝且不写库() {
        security.when(SecurityUtil::getStaff_id).thenReturn(null);
        RuntimeException error = assertThrows(RuntimeException.class,
                () -> service.save(vo("dicttype_list", "{}")));
        assertEquals("当前登录信息缺失，未保存", error.getMessage());
        verify(mapper, never()).insert(any(STableStyleConfigEntity.class));
    }
}
