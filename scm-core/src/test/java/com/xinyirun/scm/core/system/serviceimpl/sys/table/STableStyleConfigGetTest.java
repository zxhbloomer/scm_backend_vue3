package com.xinyirun.scm.core.system.serviceimpl.sys.table;

import com.xinyirun.scm.bean.system.vo.sys.table.STableStyleConfigVo;
import com.xinyirun.scm.bean.utils.security.SecurityUtil;
import com.xinyirun.scm.core.system.mapper.sys.table.STableStyleConfigMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

import java.lang.reflect.Field;

import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * 取外观配置的行为检查。
 *
 * <p>不起 Spring 容器：mapper 用替身，登录人用 Mockito 静态替身。守一件事：没有登录人或页面标识为空时
 * 不查库，直接按「没有配置」返回，让前端安静地套默认外观。
 */
class STableStyleConfigGetTest {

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
    }

    @AfterEach
    void tearDown() {
        security.close();
    }

    @Test
    void 有记录时原样返回() {
        security.when(SecurityUtil::getStaff_id).thenReturn(9L);
        STableStyleConfigVo row = new STableStyleConfigVo().setId(3).setPage_code("dicttype_list").setStyle_json("{}");
        when(mapper.selectByPageCodeAndStaff("dicttype_list", 9L)).thenReturn(row);

        assertSame(row, service.get("dicttype_list"));
    }

    @Test
    void 没有记录时返回空() {
        security.when(SecurityUtil::getStaff_id).thenReturn(9L);
        when(mapper.selectByPageCodeAndStaff("dicttype_list", 9L)).thenReturn(null);

        assertNull(service.get("dicttype_list"));
    }

    @Test
    void 登录信息缺失时不查库() {
        security.when(SecurityUtil::getStaff_id).thenReturn(null);

        assertNull(service.get("dicttype_list"));
        verifyNoInteractions(mapper);
    }

    @Test
    void 页面标识空白时不查库() {
        security.when(SecurityUtil::getStaff_id).thenReturn(9L);

        assertNull(service.get("  "));
        verifyNoInteractions(mapper);
    }
}
