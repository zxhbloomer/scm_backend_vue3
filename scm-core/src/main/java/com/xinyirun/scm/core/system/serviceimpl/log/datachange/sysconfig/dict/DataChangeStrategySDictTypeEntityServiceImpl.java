package com.xinyirun.scm.core.system.serviceimpl.log.datachange.sysconfig.dict;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONObject;
import com.alibaba.fastjson2.JSONWriter;
import com.baomidou.mybatisplus.core.toolkit.Constants;
import com.xinyirun.scm.bean.entity.sys.config.dict.SDictTypeEntity;
import com.xinyirun.scm.bean.system.vo.clickhouse.log.SLogDataChangeDetailVo;
import com.xinyirun.scm.bean.system.vo.master.user.MStaffVo;
import com.xinyirun.scm.bean.system.vo.sys.log.datachange.SDataChangeLogDetailVo;
import com.xinyirun.scm.bean.utils.annotation.AnnotationUtil;
import com.xinyirun.scm.core.system.mapper.master.user.MStaffMapper;
import com.xinyirun.scm.core.system.mapper.sys.config.dict.SDictTypeMapper;
import com.xinyirun.scm.core.system.service.log.datachange.IDataChangeStrategyService;
import com.xinyirun.scm.core.system.serviceimpl.log.datachange.LogChangeBaseServiceImpl;
import org.apache.ibatis.binding.MapperMethod;
import org.apache.ibatis.mapping.BoundSql;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.Objects;

/**
 * 字典类型表的数据变更记录。
 *
 * 这张表的增删改由 MyBatis 拦截器统一捕获。拦截器不认识字典业务，
 * 它只按实体类上的注解找到本类，再按当前的 SQL 类型调用对应的取值方法。
 * 本类负责把一次写入翻译成一条"谁、在什么时候、把哪个字典类型的哪些字段改成了什么"的记录。
 *
 * 单号填字典类型自己的编码。维护页面按单号搜索变更历史，
 * 用编码而不是主键，页面上看到的值和搜索框里输入的值才是同一个东西。
 */
@Service
public class DataChangeStrategySDictTypeEntityServiceImpl
        extends LogChangeBaseServiceImpl implements IDataChangeStrategyService {

    /** 按用户主键查姓名，记录里要显示操作人姓名而不是一串数字 */
    @Autowired
    MStaffMapper staffMapper;

    /** 按主键回查旧值和真实时间，修改前的内容与数据库里的写入时间只能从这里拿 */
    @Autowired
    SDictTypeMapper dictTypeMapper;

    /**
     * 新增字典类型。
     *
     * 新增时 MyBatis 传进来的参数就是待写入的实体，字段值已经是最终值，
     * 直接拿它组记录即可，不需要再查库。
     */
    @Override
    public SDataChangeLogDetailVo getDataChangeVoByInsert(BoundSql boundSql) {
        Object parameterObject = readEntityArgument(boundSql);
        if (!(parameterObject instanceof SDictTypeEntity entity)) {
            return null;
        }
        return buildDetailVo(entity);
    }

    /**
     * 修改前的旧值。
     *
     * 修改时入参只带新值，旧值已经不在内存里，必须按主键回查数据库。
     * 查不到说明这一行已不存在（或主键为空），此时没有旧值可记，
     * 返回空让消费端跳过这一侧，不能编造一条内容。
     */
    @Override
    public SDataChangeLogDetailVo getDataChangeVoByUpdateBefore(BoundSql boundSql) {
        Object parameterObject = readEntityArgument(boundSql);
        if (!(parameterObject instanceof SDictTypeEntity condition) || condition.getId() == null) {
            return null;
        }
        SDictTypeEntity entity = dictTypeMapper.selectById(condition.getId());
        if (entity == null) {
            return null;
        }
        return buildDetailVo(entity);
    }

    /**
     * 修改后的新值。
     *
     * 修改语句的入参已经带上要写入的新值，直接用它可以省一次查询，
     * 也让记录内容与真正执行的 SQL 保持一致。
     */
    @Override
    public SDataChangeLogDetailVo getDataChangeVoByUpdateAfter(BoundSql boundSql) {
        Object parameterObject = readEntityArgument(boundSql);
        if (!(parameterObject instanceof SDictTypeEntity entity)) {
            return null;
        }
        return buildDetailVo(entity);
    }

    /**
     * 删除字典类型。
     *
     * 删除语句的入参只有主键，而且主键的传递形式随调用方式变化：
     * 传实体、传数字、传字符串都出现过。这里逐一识别，识别不出就不记录。
     * 拿到主键后必须回查整行，否则删除之后页面上看不到被删掉的内容。
     */
    @Override
    public SDataChangeLogDetailVo getDataChangeVoByDelete(BoundSql boundSql) {
        Object parameterObject = readEntityArgument(boundSql);
        Long id = null;
        if (parameterObject instanceof SDictTypeEntity entity) {
            id = entity.getId();
        } else if (parameterObject instanceof Number number) {
            id = number.longValue();
        } else if (parameterObject != null) {
            try {
                id = Long.valueOf(String.valueOf(parameterObject));
            } catch (NumberFormatException e) {
                // 不是数字说明传进来的不是主键，放弃记录，不要让日志影响正常删除
                return null;
            }
        }
        if (id == null) {
            return null;
        }
        SDictTypeEntity entity = dictTypeMapper.selectById(id);
        if (entity == null) {
            return null;
        }
        return buildDetailVo(entity);
    }

    /**
     * 从 MyBatis 的参数对象里取出本次要记录的实体。
     *
     * 同一次业务写入，MyBatis-Plus 传参的形式并不统一：
     * 批量保存、批量修改、批量软删除把实体放在键为 et 的映射里；
     * 单条按主键修改同时放了 et 与 param1；
     * 单条新增和批量保存直接把实体本身传进来。
     * 所以三种形式都要认，只认其中一种会让另一条写入路径静默没有任何记录。
     *
     * 这里用 containsKey 判断而不用 get 判断：映射里没有这个键时 get 会抛异常，
     * 异常会一路传到拦截器再被吞掉，结果是既没有记录也没有任何提示。
     */
    private Object readEntityArgument(BoundSql boundSql) {
        Object parameterObject = boundSql.getParameterObject();
        if (parameterObject instanceof MapperMethod.ParamMap<?> paramMap) {
            if (paramMap.containsKey(Constants.ENTITY)) {
                parameterObject = paramMap.get(Constants.ENTITY);
            } else if (paramMap.containsKey("param1")) {
                parameterObject = paramMap.get("param1");
            } else {
                parameterObject = null;
            }
        }
        return parameterObject;
    }

    /**
     * 组装一条明细记录。
     *
     * 四条写入路径共用同一份组装逻辑，保证同一次修改在页面上的展示方式一致。
     * 各字段的用途：
     * 单号：字典类型编码，页面上按它搜索这次变更属于哪个字典类型；
     * 结果内容：整行字段的 JSON，页面据此并列显示改前与改后；
     * 结果类型：同一实体的类名，消费端需要靠它把 JSON 还原成对象才能逐字段比较；
     * 列清单：从实体注解读出列名与中文名的对应关系，中文名改注解即可同步，不用改这里；
     * 表主键：记录里定位具体是哪一行，日志表该列是有符号整型，因此按整型写入；
     * 操作人：主键与姓名都记，主键用于后续追查，姓名用于页面直接显示。
     */
    private SDataChangeLogDetailVo buildDetailVo(SDictTypeEntity entity) {
        SDataChangeLogDetailVo vo = new SDataChangeLogDetailVo();
        vo.setOrder_code(entity.getCode());
        vo.setClass_name(this.getClass().getCanonicalName());
        vo.setResult(JSON.toJSONString(entity, JSONWriter.Feature.LargeObject));
        vo.setResult_bean_name(entity.getClass().getCanonicalName());
        vo.setTableColumns(AnnotationUtil.getFieldNameAndDataChageLabel(entity));
        vo.setU_id(entity.getU_id());
        vo.setU_time(entity.getU_time());
        vo.setTable_id(entity.getId() == null ? null : entity.getId().intValue());
        vo.setEntity_name(SDictTypeEntity.class.getName());
        if (entity.getU_id() != null) {
            MStaffVo staffVo = staffMapper.getDetail(entity.getU_id());
            if (staffVo != null) {
                vo.setU_name(staffVo.getName());
            }
        }
        return vo;
    }

    /**
     * 按主键取单号。
     *
     * 接口要求实现，当前系统没有调用方。保留是为了让本类与其它字典以外的记录实现保持同一形状，
     * 以后若要按主键补查归属，不必再改类结构。查不到时返回空，不抛异常。
     */
    @Override
    public String getOrderCode(Integer id) {
        if (id == null) {
            return null;
        }
        SDictTypeEntity entity = dictTypeMapper.selectById(id.longValue());
        return entity == null ? null : entity.getCode();
    }

    /** 创建时间字段的展示。时间列不走注解里的扩展名，因此单独提供 */
    @Override
    public SLogDataChangeDetailVo getCTimeExtension(String param, String _json_data, String clm_name, String clm_label) {
        return buildTimeColumnVo(_json_data, clm_name, clm_label, true);
    }

    /** 修改时间字段的展示，与创建时间同理 */
    @Override
    public SLogDataChangeDetailVo getUTimeExtension(String param, String _json_data, String clm_name, String clm_label) {
        return buildTimeColumnVo(_json_data, clm_name, clm_label, false);
    }

    /**
     * 组装时间列的展示内容。
     *
     * 创建时间与修改时间由框架在写库时自动填充，调用方传来的 JSON 里往往是空值或旧值，
     * 直接使用会显示成空白或错误时间。这里按主键回查数据库，用库里真实写入的时间，
     * 页面上看到的时间才和数据库一致。查不到就不填值，交给页面显示为空。
     */
    private SLogDataChangeDetailVo buildTimeColumnVo(String _json_data, String clm_name, String clm_label, boolean create) {
        SLogDataChangeDetailVo vo = new SLogDataChangeDetailVo();
        vo.setClm_name(clm_name);
        vo.setClm_label(clm_label);
        if (Objects.isNull(_json_data)) {
            return vo;
        }
        SDictTypeEntity entity = JSONObject.parseObject(_json_data, SDictTypeEntity.class);
        SDictTypeEntity db = dictTypeMapper.selectById(entity.getId());
        if (db != null) {
            LocalDateTime time = create ? db.getC_time() : db.getU_time();
            vo.setNew_value(time);
            vo.setOld_value(time);
        }
        return vo;
    }
}
