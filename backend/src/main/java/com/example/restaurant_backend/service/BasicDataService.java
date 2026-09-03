package com.example.restaurant_backend.service;

import com.example.restaurant_backend.dto.DishRequest;
import com.example.restaurant_backend.dto.DishResponse;
import com.example.restaurant_backend.entity.Dish;
import com.example.restaurant_backend.entity.DishCategory;
import com.example.restaurant_backend.entity.DishStatus;
import com.example.restaurant_backend.exception.ResourceNotFoundException;
import com.example.restaurant_backend.repository.DishCategoryRepository;
import com.example.restaurant_backend.repository.DishRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * 基础数据服务：负责菜品分类、菜品等基础数据的查询与维护
 * （桌台已迁移到 TableService，见追加开发 §7）。
 * 业务规则集中在 Service 层：Controller 不写业务，Repository 不写校验；
 * 新增/编辑菜品时统一在此做分类存在性、同分类重名检查，并把实体转成 DTO 返回。
 */
@Service
public class BasicDataService {

    private final DishCategoryRepository dishCategoryRepository;
    private final DishRepository dishRepository;

    /**
     * 构造方法注入 Repository（Spring 自动装配）。
     * 使用构造方法注入而不是字段注入，好处是依赖清晰、不可变，且单测里可以直接 new 并传入 Mock。
     */
    public BasicDataService(DishCategoryRepository dishCategoryRepository,
                            DishRepository dishRepository) {
        this.dishCategoryRepository = dishCategoryRepository;
        this.dishRepository = dishRepository;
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
        validateImageUrl(request.imageUrl());

        Dish dish = new Dish();
        dish.setCategory(category);
        dish.setName(request.name().trim());
        dish.setSalePrice(request.salePrice());
        dish.setStatus(request.status());
        dish.setDescription(request.description());
        dish.setImageUrl(trimToNull(request.imageUrl()));
        // 推荐标记：不传（null）统一按 false 落库，"店长推荐"必须由管理员显式开启
        dish.setRecommended(Boolean.TRUE.equals(request.recommended()));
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
        validateImageUrl(request.imageUrl());

        dish.setCategory(category);
        dish.setName(request.name().trim());
        dish.setSalePrice(request.salePrice());
        dish.setStatus(request.status());
        dish.setDescription(request.description());
        dish.setImageUrl(trimToNull(request.imageUrl()));
        dish.setRecommended(Boolean.TRUE.equals(request.recommended()));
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
     * 推荐标记对 null（旧数据加列后历史菜品的推荐值为空）安全补 false：
     * 不补的话前端会收到 null 或显示异常，补 false 表示"历史菜品不是店长推荐"。
     */
    private DishResponse toResponse(Dish dish) {
        return new DishResponse(
                dish.getId(),
                dish.getCategory().getId(),
                dish.getCategory().getName(),
                dish.getName(),
                dish.getSalePrice(),
                dish.getStatus(),
                dish.getDescription(),
                dish.getImageUrl(),
                Boolean.TRUE.equals(dish.getRecommended())
        );
    }

    /**
     * 图片地址清洗：去掉首尾空格；空白字符串视为未填，存 null（与"不传"等价）。
     */
    private String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String cleaned = value.trim();
        return cleaned.isEmpty() ? null : cleaned;
    }

    /**
     * 图片地址合法性校验（追加开发 §6.1"只保存站内相对地址或合法 URL 字符串"）：
     * 允许为空（前端显示默认图）；非空时必须是以 "/" 开头的站内相对路径
     * （如 /dishes/kung-pao-chicken.webp）或以 http:// / https:// 开头的合法地址，
     * 其余（如 ftp、相对无斜杠路径）直接拒绝，避免前端拿到无法展示的地址。
     * 说明：只校验形态，不联网验证也不处理上传（本轮不做文件上传/对象存储）。
     */
    private void validateImageUrl(String imageUrl) {
        String url = trimToNull(imageUrl);
        if (url == null) {
            return;
        }
        if (url.startsWith("/") || url.startsWith("http://") || url.startsWith("https://")) {
            return;
        }
        throw new IllegalArgumentException("图片地址必须是站内相对路径（/dishes/...）或以 http(s):// 开头的地址");
    }
}
