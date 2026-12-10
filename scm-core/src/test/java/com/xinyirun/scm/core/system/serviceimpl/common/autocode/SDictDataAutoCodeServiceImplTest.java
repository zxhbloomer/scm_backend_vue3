package com.xinyirun.scm.core.system.serviceimpl.common.autocode;

import com.xinyirun.scm.bean.entity.sys.syscode.SCodeEntity;
import com.xinyirun.scm.bean.system.ao.result.UpdateResultAo;
import com.xinyirun.scm.bean.system.result.utils.v1.UpdateResultUtil;
import com.xinyirun.scm.common.constant.DictConstant;
import com.xinyirun.scm.common.exception.system.BusinessException;
import com.xinyirun.scm.core.system.service.sys.platform.syscode.ISCodeService;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** 字典键值取号类：类型常量固定，取号结果原样带回，取号失败由异常表达 */
class SDictDataAutoCodeServiceImplTest {

    @Test
    void autoCode_asksCodeServiceWithDictDataType() {
        ISCodeService codeService = mock(ISCodeService.class);
        SCodeEntity row = new SCodeEntity();
        row.setCode("DD202612090001");
        UpdateResultAo<SCodeEntity> ok = UpdateResultUtil.OK(row);
        when(codeService.createCode(DictConstant.DICT_SYS_CODE_TYPE_S_DICT_DATA))
                .thenReturn(ok);

        SDictDataAutoCodeServiceImpl service = new SDictDataAutoCodeServiceImpl();
        service.service = codeService;

        assertEquals("DD202612090001", service.autoCode().getCode());
    }

    @Test
    void autoCode_passesCodeServiceErrorUp() {
        ISCodeService codeService = mock(ISCodeService.class);
        when(codeService.createCode(DictConstant.DICT_SYS_CODE_TYPE_S_DICT_DATA))
                .thenThrow(new BusinessException("服务器繁忙，请稍后再试!(s_dict_data)"));

        SDictDataAutoCodeServiceImpl service = new SDictDataAutoCodeServiceImpl();
        service.service = codeService;

        BusinessException error = assertThrows(BusinessException.class, service::autoCode);
        assertTrue(error.getMessage().contains("s_dict_data"));
    }
}
