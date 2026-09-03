package com.example.restaurant_backend.service;

import com.example.restaurant_backend.dto.DishRequest;
import com.example.restaurant_backend.dto.DishResponse;
import com.example.restaurant_backend.entity.DiningTable;
import com.example.restaurant_backend.entity.Dish;
import com.example.restaurant_backend.entity.DishCategory;
import com.example.restaurant_backend.entity.DishStatus;
import com.example.restaurant_backend.exception.ResourceNotFoundException;
import com.example.restaurant_backend.repository.DiningTableRepository;
import com.example.restaurant_backend.repository.DishCategoryRepository;
import com.example.restaurant_backend.repository.DishRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * 基础数据服务：负责菜品分类、菜品、餐桌等基础数据的查询与维护。
 * 业务规则集中在 Service 层：Controller 不写业务，Repository 不写校验；
 * 新增/编辑菜品时统一在此做分类存在性、同分类重名检查，并把实体转成 DTO 返回。
 */
@Service
public class BasicDataService {

    private final DishCategoryRepository dishCategoryRepository;
    private final DishRepository dishRepository;
    private final DiningTableRepository diningTableRepository;

    /**
     * 构造方法注入 Repository（Spring 自动装配）。
     * 使用构造方法注入而不是字段注入，好处是依赖清晰、不可变，且单测里可以直接 new 并传入 Mock。
     */
    public BasicDataService(DishCategoryRepository dishCategoryRepository,
                            DishRepository dishRepository,
                            DiningTableRepository diningTableRepository) {
        this.dishCategoryRepository = dishCategoryRepository;
        this.dishRepository = dishRepository;
        this.diningTableRepository = diningTableRepository;
    }

    /**
     * 查询启用的菜品分类列表。
     * 业务规则：只返回 enabled=true 的分类，并按 sortNo 升序排列；
     * 排序与过滤由 DishCategoryRepository.findByEnabledTrueOrderBySortNoAsc() 完成，这里只做转发。
     */
    public List<DishCategory> listCategories() {
        return dishCategoryRepository.findByEnabledTrueOrderBySortNoAsc();
    }

    /**
     * 菜品列表查询，支持按关键词、分类、状态组合筛选。
     * 三个参数均可为空：为空表示不按该条件过滤；仅中文模糊匹配菜名。
     * 返回 DishResponse 列表，避免把 JPA 关联对象直接暴露给前端。
     */
    public List<DishResponse> listDishes(String keyword, Long categoryId, DishStatus status) {
        return dishRepository.search(keyword, categoryId, status).stream()
                .map(this::toResponse)
                .toList();
    }

    /**
     * 新增菜品。
     * 前置检查（依次）：
     * 1. 分类必须存在，否则抛 ResourceNotFoundException（将由全局异常处理转为 404）；
     * 2. 菜名非空、售价大于 0 由 Bean Validation 在 Controller 层校验；
     * 3. 同一分类下不能有同名菜品，否则抛出带明确提示的异常，不覆盖旧数据。
     * 成功后返回转换好的 DishResponse（不直接返回 Dish 实体）。
     */
    @Transactional
    public DishResponse createDish(DishRequest request) {
        DishCategory category = getCategoryOrThrow(request.categoryId());
        checkDuplicateName(request.categoryId(), request.name(), null);

        Dish dish = new Dish();
        dish.setCategory(category);
        dish.setName(request.name().trim());
        dish.setSalePrice(request.salePrice());
        dish.setStatus(request.status());
        dish.setDescription(request.description());
        return toResponse(dishRepository.save(dish));
    }

    /**
     * 编辑指定菜品。
     * 前置检查（依次）：
     * 1. 菜品必须存在，否则抛 ResourceNotFoundException（404）；
     * 2. 分类必须存在，否则抛 ResourceNotFoundException（404）；
     * 3. 排除自身后，同分类下不能有其他同名菜品；
     * 4. 菜名、售价校验由 Bean Validation 完成。
     * 成功返回更新后的 DishResponse。
     */
    @Transactional
    public DishResponse updateDish(Long id, DishRequest request) {
        Dish dish = dishRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("菜品不存在：" + id));
        DishCategory category = getCategoryOrThrow(request.categoryId());
        checkDuplicateName(request.categoryId(), request.name(), id);

        dish.setCategory(category);
        dish.setName(request.name().trim());
        dish.setSalePrice(request.salePrice());
        dish.setStatus(request.status());
        dish.setDescription(request.description());
        return toResponse(dishRepository.save(dish));
    }

    /**
     * 删除菜品（从 dish 表移除，收银菜单不再出现）。
     * 规则（第4天文档 §4.1）：
     * 1. 菜品不存在时抛 ResourceNotFoundException（404）；
     * 2. 删除只作用于 dish 表，绝不触碰 sales_order_item：
     *    历史订单明细保存着 dishId/dishNameSnapshot/unitPrice 快照，删除菜谱后
     *    历史订单仍按快照展示与结算（报表统计同样用快照），不能级联删除明细；
     * 3. 已加入 OPEN 订单的明细仍然保留，可凭快照继续结账，删除只影响"后续新增明细"。
     * 安全说明：SalesOrderItem 只保存 dishId 数值、没有配置指向 Dish 的 JPA 关联，
     * Hibernate 删除菜品不会触发级联；SQL 层也没有外键约束，因此删除不会失败。
     */
    @Transactional
    public void deleteDish(Long id) {
        dishRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("菜品不存在：" + id));
        dishRepository.deleteById(id);
    }

    /**
     * 查询所有餐桌，按桌号升序。
     * 说明：餐桌字段与接口合同完全一致（id、tableNo、capacity、status），
     * 文档未单独定义餐桌 DTO，因此直接返回实体。
     */
    public List<DiningTable> listTables() {
        return diningTableRepository.findAllByOrderByTableNoAsc();
    }

    /**
     * 按分类 ID 查找分类；不存在时抛出 ResourceNotFoundException。
     */
    private DishCategory getCategoryOrThrow(Long categoryId) {
        return dishCategoryRepository.findById(categoryId)
                .orElseThrow(() -> new ResourceNotFoundException("分类不存在：" + categoryId));
    }

    /**
     * 同分类重名检查。
     * excludeId 为 null 表示新增（检查全部分类内菜品）；不为 null 表示编辑（排除自身）。
     * 重名时抛出 IllegalArgumentException，全局异常处理任务（文档 §9）将把它映射为 400。
     */
    private void checkDuplicateName(Long categoryId, String name, Long excludeId) {
        String cleanName = name == null ? null : name.trim();
        boolean duplicated = excludeId == null
                ? dishRepository.existsByCategory_IdAndName(categoryId, cleanName)
                : dishRepository.existsByCategory_IdAndNameAndIdNot(categoryId, cleanName, excludeId);
        if (duplicated) {
            throw new IllegalArgumentException("同一分类下已存在同名菜品：" + cleanName);
        }
    }

    /**
     * 把 Dish 实体转换成 DishResponse DTO。
     * 只复制接口需要的字段，并扁平化分类信息，避免 JSON 嵌套出现无限的关联对象。
     */
    private DishResponse toResponse(Dish dish) {
        return new DishResponse(
                dish.getId(),
                dish.getCategory().getId(),
                dish.getCategory().getName(),
                dish.getName(),
                dish.getSalePrice(),
                dish.getStatus(),
                dish.getDescription()
        );
    }
}
