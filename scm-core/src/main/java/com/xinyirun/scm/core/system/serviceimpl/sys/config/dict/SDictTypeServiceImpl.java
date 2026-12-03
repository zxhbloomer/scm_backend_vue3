package com.xinyirun.scm.core.system.serviceimpl.sys.config.dict;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.xinyirun.scm.bean.entity.sys.config.dict.SDictTypeEntity;
import com.xinyirun.scm.bean.system.ao.result.CheckResultAo;
import com.xinyirun.scm.bean.system.ao.result.InsertResultAo;
import com.xinyirun.scm.bean.system.ao.result.UpdateResultAo;
import com.xinyirun.scm.bean.system.result.utils.v1.CheckResultUtil;
import com.xinyirun.scm.bean.system.result.utils.v1.InsertResultUtil;
import com.xinyirun.scm.bean.system.result.utils.v1.UpdateResultUtil;
import com.xinyirun.scm.bean.system.vo.common.export.ExportFieldItemVo;
import com.xinyirun.scm.bean.system.vo.common.export.ExportFieldVo;
import com.xinyirun.scm.bean.system.vo.sys.config.dict.SDictDataVo;
import com.xinyirun.scm.bean.system.vo.sys.config.dict.SDictTypeExportVo;
import com.xinyirun.scm.bean.system.vo.sys.config.dict.SDictTypeStatisticsVo;
import com.xinyirun.scm.bean.system.vo.sys.config.dict.SDictTypeVo;
import com.xinyirun.scm.bean.system.vo.sys.table.STableColumnConfigVo;
import com.xinyirun.scm.bean.utils.security.SecurityUtil;
import com.xinyirun.scm.common.constant.SystemConstants;
import com.xinyirun.scm.common.exception.system.BusinessException;
import com.xinyirun.scm.common.utils.bean.BeanUtilsSupport;
import com.xinyirun.scm.common.utils.datasource.DataSourceHelper;
import com.xinyirun.scm.core.system.mapper.sys.config.dict.SDictDataMapper;
import com.xinyirun.scm.core.system.mapper.sys.config.dict.SDictTypeMapper;
import com.xinyirun.scm.core.formula.CalcSortResolver;
import com.xinyirun.scm.core.system.mapper.sys.table.STableColumnConfigMapper;
import com.xinyirun.scm.core.system.service.sys.config.dict.ISDictTypeService;
import com.xinyirun.scm.core.system.serviceimpl.base.v1.BaseServiceImpl;
import com.xinyirun.scm.core.system.utils.mybatis.PageUtil;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.data.redis.core.Cursor;
import org.springframework.data.redis.core.RedisCallback;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.core.ScanOptions;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * <p>
 * 字典类型表、字典主表 服务实现类
 * </p>
 *
 * @author zxh
 * @since 2019-08-23
 */
@Slf4j
@Service
public class SDictTypeServiceImpl extends BaseServiceImpl<SDictTypeMapper, SDictTypeEntity> implements ISDictTypeService {

    @Autowired
    private SDictTypeMapper mapper;

    @Autowired
    private CacheManager cacheManager;

    @Autowired
    private RedisTemplate redisTemplate;

    @Autowired
    private STableColumnConfigMapper tableColumnConfigMapper;

    @Autowired
    private CalcSortResolver calcSortResolver;

    @Autowired
    private SDictDataMapper dictDataMapper;

    /**
     * 页面允许排序的字段。
     *
     * 排序参数会原样拼进排序子句，能排的只能是表头上有排序图标的字段：
     * 编码、名称、启用状态、创建时间、更新时间，以及关联员工表带出的创建人、更新人姓名；
     * 其余字段一律不参与排序，避免请求参数把任意内容带进排序语句。
     */
    private static final Set<String> SORTABLE_FIELDS = Set.of(
            "code", "name", "is_del", "c_time", "u_time", "c_name", "u_name");

    /**
     * 没有指定排序或指定了不允许的字段时使用的排序，按创建时间倒序，与页面默认显示一致
     */
    private static final String DEFAULT_SORT = "-c_time";

    /**
     * 字典类型维护页在页面表里的编码，列配置按它关联；导出字段清单只取这一页的列
     */
    private static final String PAGE_CODE = "P00000035";

    /**
     * 列配置里表示「数据列」的取值，其余取值（操作按钮列、页面自算列、分组父列）不参与导出
     */
    private static final String COLUMN_TYPE_DATA = "0";

    /**
     * 主表里由页面算出来、数据行本身没有对应属性的字段，判断能否导出时单独放行
     */
    private static final Set<String> CALCULATED_MAIN_FIELD_KEYS = Set.of("items", "status");

    /**
     * 把数据对象转成按字段名取值的 Map，判断字段清单里的列能否取到值、导出时按字段名取单元格都用它
     */
    private static final ObjectMapper OBJECT_MAPPER = JsonMapper.builder().build();

    /**
     * 字典类型数据行的字段名集合，用一个空对象取一次；
     * 列配置登记了、但这里没有的字段，说明后端取不到值，导出时置灰不可勾选
     */
    private static final Map<String, Object> DICT_TYPE_FIELD_VALUES =
        OBJECT_MAPPER.convertValue(new SDictTypeVo(), new TypeReference<Map<String, Object>>() {});

    /**
     * 获取列表，页面查询
     *
     * @param searchCondition 查询条件
     * @return 分页后的字典类型数据
     */
    @Override
    public IPage<SDictTypeVo> selectPage(SDictTypeVo searchCondition) {
        // 入参就是这个 VO，外部可以直接把 calcSortSql 绑进来（@JsonIgnore 只管序列化，拦不住请求参数绑定），
        // 所以入口先无条件置空，只允许下面自己编译出来的值写回去
        searchCondition.setCalcSortSql(null);
        // 分页条件
        Page<SDictTypeVo> pageCondition =
            new Page(searchCondition.getPageCondition().getCurrent(), searchCondition.getPageCondition().getSize());
        String calcSortSql = resolveCalcSortSql(searchCondition);
        if (calcSortSql == null) {
            // 通过page进行排序，只接受白名单里的字段
            PageUtil.setSort(pageCondition, resolveSort(searchCondition.getPageCondition().getSort()));
        } else {
            // 计算列排序由 mapper 里的 order by 承担；分页插件这边不能再拼一次排序，否则同一条 SQL 会出现两个 order by
            searchCondition.setCalcSortSql(calcSortSql);
        }
        return mapper.selectPage(pageCondition, searchCondition);
    }

    /**
     * 把前端传来的「计算列名:方向」编译成可以直接拼进 order by 的内容。
     *
     * <p>编译逻辑与其它列表页共用 {@link CalcSortResolver}，这里只负责带本页的页面编码与主表别名；
     * 任何一步不成立都返回 null（不排序、只打 warn），列表不能因为一个公式编不过就整页报错。
     *
     * @param searchCondition 列表查询条件，读 calcColumn 与 calcSort
     * @returns 形如 {@code (t.amount * 1.13) desc, t.id} 的排序内容；不排序时返回 null
     */
    private String resolveCalcSortSql(SDictTypeVo searchCondition) {
        return calcSortResolver.resolve(
            PAGE_CODE, searchCondition.getCalcColumn(), searchCondition.getCalcSort(), "t");
    }

    /**
     * 获取列表，查询所有数据
     *
     * @param searchCondition 查询条件
     * @return 字典类型数据
     */
    @Override
    public List<SDictTypeVo> select(SDictTypeVo searchCondition) {
        // 查询 数据
        List<SDictTypeVo> list = mapper.select(searchCondition);
        return list;
    }

    /**
     * 检查页面传来的排序内容是否可以落到排序子句里。
     *
     * 页面传的形式是字段名表示升序、减号加字段名表示降序；不在白名单里就整个换成默认排序，
     * 不做部分保留，这样调用方拿到的要么是按指定字段排的，要么是按默认的更新时间倒序排的。
     *
     * @param sort 页面传来的排序内容
     * @return 可以参与排序的内容
     */
    private String resolveSort(String sort) {
        if (sort == null || sort.isBlank()) {
            return DEFAULT_SORT;
        }
        String field = sort.startsWith("-") ? sort.substring(1) : sort;
        if (!SORTABLE_FIELDS.contains(field)) {
            return DEFAULT_SORT;
        }
        return sort;
    }

    /**
     * 统计总条数、正常使用条数、已停用条数
     *
     * @param searchCondition 查询条件，只使用编码与名称，不使用启用状态
     * @return 三个统计数字
     */
    @Override
    public SDictTypeStatisticsVo selectStatistics(SDictTypeVo searchCondition) {
        return mapper.selectStatistics(searchCondition);
    }

    /**
     * 获取列表，根据id查询所有数据
     *
     * @param searchCondition
     * @return
     */
    @Override
    public List<SDictTypeVo> selectIdsIn(List<SDictTypeVo> searchCondition) {
        // 查询 数据
        List<SDictTypeVo> list = mapper.selectIdsIn(searchCondition);
        return list;
    }

    /**
     * 批量导入逻辑
     *
     * @param entityList
     * @return
     */
    @CacheEvict(value = SystemConstants.CACHE_PC.CACHE_DICT_TYPE, allEntries=true)
    @Transactional(rollbackFor = Exception.class)
    @Override
    public boolean saveBatches(List<SDictTypeEntity> entityList) {
        return super.saveBatch(entityList, 500);
    }

    /**
     * 批量删除复原
     * @param searchCondition
     * @return
     */
    @CacheEvict(value = SystemConstants.CACHE_PC.CACHE_DICT_TYPE, allEntries=true)
    @Transactional(rollbackFor = Exception.class)
    @Override
    public void deleteByIdsIn(List<SDictTypeVo> searchCondition) {
        List<SDictTypeVo> list = mapper.selectIdsIn(searchCondition);
        list.forEach(
            bean -> {
                bean.setIs_del(!bean.getIs_del());
            }
        );
        List<SDictTypeEntity> entities = BeanUtilsSupport.copyProperties(list, SDictTypeEntity.class);
        saveOrUpdateBatch(entities, 500);
    }

    /**
     * 插入一条记录（选择字段，策略插入）
     * @param entity 实体对象
     * @return
     */
    @CacheEvict(value = SystemConstants.CACHE_PC.CACHE_DICT_TYPE, 
                key = "T(com.xinyirun.scm.common.utils.datasource.DataSourceHelper).getCurrentDataSourceName() + '::' + #entity.code")
    @Transactional(rollbackFor = Exception.class)
    @Override
    public InsertResultAo<Integer> insert(SDictTypeEntity entity) {
        // 插入前check
        CheckResultAo cr = checkLogic(entity.getCode());
        if (!cr.isSuccess()) {
            throw new BusinessException(cr.getMessage());
        }
        entity.setIs_del(false);
        // 插入逻辑保存
        return InsertResultUtil.OK(mapper.insert(entity));
    }

    /**
     * 更新一条记录（选择字段，策略更新）
     * @param entity 实体对象
     * @return
     */
    @CacheEvict(value = SystemConstants.CACHE_PC.CACHE_DICT_TYPE, 
                key = "T(com.xinyirun.scm.common.utils.datasource.DataSourceHelper).getCurrentDataSourceName() + '::' + #entity.code")
    @Transactional(rollbackFor = Exception.class)
    @Override
    public UpdateResultAo<Integer> update(SDictTypeEntity entity) {
        // 更新前check
        CheckResultAo cr = checkLogic(entity.getCode());
        if (!cr.isSuccess()) {
            throw new BusinessException(cr.getMessage());
        }
        // 更新逻辑保存
//        entity.setU_id(null);
//        entity.setU_time(null);
        return UpdateResultUtil.OK(mapper.updateById(entity));
    }

    /**
     * 获取列表，查询所有数据
     *
     * @param code
     * @return
     */
    @Override
    public List<SDictTypeVo> selectByCode(String code) {
        // 查询 数据
        List<SDictTypeVo> list = mapper.selectByCode(code);
        return list;
    }

    /**
     * 为excel做的check，仅仅是为了尝试是否能够反射调用
     * @param vo
     * @return
     */
    @Override
    public Boolean testCheck(SDictTypeEntity vo) {
        return true;
    }

    /**
     * 部分 导出
     *
     * @param searchConditionList
     * @return
     */
    @Override
    public List<SDictTypeExportVo> selectListExport(List<SDictTypeVo> searchConditionList) {
        return mapper.selectListExport(searchConditionList);
    }

    /**
     * 全部导出
     *
     * @param searchCondition
     * @return
     */
    @Override
    public List<SDictTypeExportVo> selectAllExport(SDictTypeVo searchCondition) {
        return mapper.selectAllExport(searchCondition);
    }

    /**
     * 按查询条件取导出用的主表数据
     *
     * @param searchCondition 查询条件
     * @return 字典类型数据，每行带出未删除的键值条数
     */
    @Override
    public List<SDictTypeVo> selectForExport(SDictTypeVo searchCondition) {
        return mapper.selectForExport(searchCondition);
    }

    /**
     * 查询字典类型当前已经进缓存的编码。
     *
     * 一个缓存项在存储里的键由三段组成：缓存名、当前租户的数据源名、字典类型编码。
     * 这里按前两段做前缀扫描，用游标分批取，不一次把整个库的键都取上来；
     * 取到后只留下编码那一段，页面拿到这些编码逐行比对，就知道哪一行已经有缓存。
     *
     * @return 已经进缓存的字典类型编码
     */
    @Override
    public List<String> selectCachedCodes() {
        String prefix = SystemConstants.CACHE_PC.CACHE_DICT_TYPE + "::"
            + DataSourceHelper.getCurrentDataSourceName() + "::";
        ScanOptions options = ScanOptions.scanOptions().match(prefix + "*").count(1000).build();
        List<String> codes = new ArrayList<>();
        redisTemplate.execute((RedisCallback<Object>) connection -> {
            try (Cursor<byte[]> cursor = connection.keyCommands().scan(options)) {
                while (cursor.hasNext()) {
                    String key = new String(cursor.next(), StandardCharsets.UTF_8);
                    codes.add(key.substring(prefix.length()));
                }
            }
            return null;
        });
        return codes;
    }

    /**
     * 清空字典类型缓存
     *
     * 新增、修改、删除字典本身都会清缓存，这个方法给页面上的手工清理入口使用，
     * 例如缓存与库里的数据对不上时，由操作人主动清一次。
     *
     * @return 是否清理成功，缓存不存在时返回否
     */
    @Override
    public boolean refreshCache() {
        Cache cache = cacheManager.getCache(SystemConstants.CACHE_PC.CACHE_DICT_TYPE);
        if (cache == null) {
            return false;
        }
        cache.clear();
        return true;
    }

    /**
     * 取导出弹窗用的字段清单
     *
     * @return 主表与明细两组字段
     */
    @Override
    public ExportFieldVo exportFields() {
        ExportFieldVo fields = new ExportFieldVo();
        fields.setMainFields(selectMainExportFields());
        fields.setItemFields(selectItemExportFields());
        return fields;
    }

    /**
     * 主表字段取页面列配置里的数据列
     *
     * 列设置按人保存，这里取当前员工本人的配置；
     * 查询时不给 is_enable 赋值，列配置会返回全部列，隐藏列也一并带出来，由页面画删除线；
     * 再按数据列、非分组父列、未删除筛一遍，顺序沿用列配置的排序。
     *
     * @return 主表可选字段，当前员工还没保存过列设置时为空
     */
    private List<ExportFieldItemVo> selectMainExportFields() {
        STableColumnConfigVo condition = new STableColumnConfigVo();
        condition.setPage_code(PAGE_CODE);
        List<STableColumnConfigVo> columns = tableColumnConfigMapper.list(condition, SecurityUtil.getStaff_id());
        List<ExportFieldItemVo> fields = new ArrayList<>();
        for (STableColumnConfigVo column : columns) {
            if (Boolean.TRUE.equals(column.getIs_delete())
                || Integer.valueOf(1).equals(column.getIs_group())
                || !COLUMN_TYPE_DATA.equals(column.getColumn_type())) {
                continue;
            }
            ExportFieldItemVo field = new ExportFieldItemVo(column.getName(), column.getLabel());
            field.setSort(column.getSort());
            // 列配置里停用的列在页面上不显示，导出时也不包含
            field.setHidden(Boolean.FALSE.equals(column.getIs_enable()));
            field.setExportable(isExportable(column.getName()));
            fields.add(field);
        }
        return fields;
    }

    /**
     * 明细字段取明细表自身的列定义
     *
     * 明细表不登记在列配置里，表头用列注释；更新时间这列的注释是空的，固定用中文表头，
     * 其余注释为空时按列名显示，保证页面上每一项都有可读的名字。
     *
     * @return 明细可选字段
     */
    private List<ExportFieldItemVo> selectItemExportFields() {
        List<ExportFieldItemVo> fields = new ArrayList<>();
        for (SDictDataVo column : dictDataMapper.selectTableColumns()) {
            String key = column.getColumn_name();
            String label = column.getColumn_comment();
            if ("u_time".equals(key)) {
                label = "更新时间";
            } else if (label == null || label.isBlank()) {
                label = key;
            }
            fields.add(new ExportFieldItemVo(key, label));
        }
        return fields;
    }

    /**
     * 这一列能不能从数据行取到值
     *
     * 数据行里有同名字段就能取到；键值预览与启用状态是页面算出来的两列，按可导出处理。
     *
     * @param key 字段名
     * @return 能否取到值
     */
    private boolean isExportable(String key) {
        return DICT_TYPE_FIELD_VALUES.containsKey(key) || CALCULATED_MAIN_FIELD_KEYS.contains(key);
    }

    /**
     * check逻辑
     * @return
     */
    public CheckResultAo checkLogic(String _code){
        // code查重
        List<SDictTypeVo> list = selectByCode(_code);
        if(list.size() > 1){
            return CheckResultUtil.NG("字典类型出现重复", list);
        }

        return CheckResultUtil.OK();
    }
}
