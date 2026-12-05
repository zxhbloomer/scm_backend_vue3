package com.xinyirun.scm.controller.sys.table;

import com.xinyirun.scm.bean.system.vo.sys.table.STableConfigSaveAllVo;
import com.xinyirun.scm.bean.system.vo.sys.table.STableStyleConfigVo;
import com.xinyirun.scm.bean.system.vo.sys.table.STableStylePresetVo;
import com.xinyirun.scm.core.system.service.sys.table.ISTableStyleConfigService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.validation.beanvalidation.LocalValidatorFactoryBean;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 三个预设端点的路径、方法与入参校验。
 *
 * <p>用 standalone MockMvc 只挂控制器与一个 mock 服务，不启动 Spring 上下文，避免拉起全局
 * 异常处理器与安全过滤链。参数校验单独挂一个 Bean Validation 校验器，让 @Valid 在测试里生效。
 */
@ExtendWith(MockitoExtension.class)
class STableStylePresetControllerTest {

    @Mock
    private ISTableStyleConfigService service;

    @InjectMocks
    private STableStyleConfigController controller;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        LocalValidatorFactoryBean validator = new LocalValidatorFactoryBean();
        validator.afterPropertiesSet();
        mockMvc = MockMvcBuilders.standaloneSetup(controller).setValidator(validator).build();
    }

    @Test
    void 三个端点的路径与方法正确() throws Exception {
        when(service.getPreset(any(STableStylePresetVo.class))).thenReturn(new STableStylePresetVo());
        when(service.savePreset(any(STableStylePresetVo.class))).thenReturn(new STableStylePresetVo());
        when(service.saveAll(any(STableConfigSaveAllVo.class))).thenReturn(new STableStyleConfigVo());

        mockMvc.perform(post("/api/v1/table/style/preset/get")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"page_code\":\"p1\"}"))
                .andExpect(status().isOk());
        mockMvc.perform(post("/api/v1/table/style/preset/save")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"page_code\":\"p1\",\"preset_json\":\"{}\"}"))
                .andExpect(status().isOk());
        mockMvc.perform(post("/api/v1/table/style/save-all")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"page_code\":\"p1\"}"))
                .andExpect(status().isOk());

        verify(service).getPreset(any(STableStylePresetVo.class));
        verify(service).savePreset(any(STableStylePresetVo.class));
        verify(service).saveAll(any(STableConfigSaveAllVo.class));
    }

    @Test
    void 预设保存缺页面标识时返回校验错误且不进服务() throws Exception {
        mockMvc.perform(post("/api/v1/table/style/preset/save")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"page_code\":\"\",\"preset_json\":\"{}\"}"))
                .andExpect(status().isBadRequest());

        verify(service, never()).savePreset(any(STableStylePresetVo.class));
    }

    @Test
    void 预设获取只传页面标识() throws Exception {
        when(service.getPreset(any(STableStylePresetVo.class))).thenReturn(new STableStylePresetVo());

        mockMvc.perform(post("/api/v1/table/style/preset/get")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"page_code\":\"p1\"}"))
                .andExpect(status().isOk());

        verify(service).getPreset(any(STableStylePresetVo.class));
    }
}
