package com.xinyirun.scm.core.system.serviceimpl.sys.table;

import com.xinyirun.scm.bean.system.vo.sys.table.SColumnTemplateVo;
import com.xinyirun.scm.bean.utils.security.SecurityUtil;
import com.xinyirun.scm.core.system.mapper.sys.table.SColumnTemplateMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

import java.lang.reflect.Field;
import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 模板列表的行为检查：页面标识为空时不查库，直接给空列表。
 */
class SColumnTemplateListTest {

    private static final long STAFF_ID = 9L;

    private SColumnTemplateMapper mapper;
    private SColumnTemplateServiceImpl service;
    private MockedStatic<SecurityUtil> security;

    @BeforeEach
    void setUp() throws Exception {
        mapper = mock(SColumnTemplateMapper.class);
        service = new SColumnTemplateServiceImpl();
        set("sColumnTemplateMapper", mapper);
        security = mockStatic(SecurityUtil.class);
        security.when(SecurityUtil::getStaff_id).thenReturn(STAFF_ID);
    }

    @AfterEach
    void tearDown() {
        security.close();
    }

    private void set(String name, Object value) throws Exception {
        Field f = SColumnTemplateServiceImpl.class.getDeclaredField(name);
        f.setAccessible(true);
        f.set(service, value);
    }

    @Test
    void blankPageCodeReturnsEmptyWithoutQuery() {
        List<SColumnTemplateVo> result = service.list("  ");

        assertTrue(result.isEmpty());
        verify(mapper, never()).selectByPageCode(any(), anyLong());
    }

    @Test
    void normalPageCodeQueriesWithCurrentStaff() {
        when(mapper.selectByPageCode("dict_type_list", STAFF_ID))
                .thenReturn(Collections.singletonList(new SColumnTemplateVo()));

        List<SColumnTemplateVo> result = service.list("dict_type_list");

        assertEquals(1, result.size());
        verify(mapper).selectByPageCode("dict_type_list", STAFF_ID);
    }
}
