package com.example.restaurant_backend.config;

import com.example.restaurant_backend.entity.DiningTable;
import com.example.restaurant_backend.entity.Dish;
import com.example.restaurant_backend.entity.DishCategory;
import com.example.restaurant_backend.entity.DishStatus;
import com.example.restaurant_backend.entity.OrderStatus;
import com.example.restaurant_backend.entity.TableStatus;
import com.example.restaurant_backend.repository.DiningTableRepository;
import com.example.restaurant_backend.repository.DishCategoryRepository;
import com.example.restaurant_backend.repository.DishRepository;
import com.example.restaurant_backend.repository.SalesOrderRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.CommandLineRunner;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;

/**
 * 演示数据初始化器。
 * 职责：应用启动后自动写入一次演示数据，让前端第一次联调时就能看到分类、菜品和餐桌。
 * 执行时机：实现 CommandLineRunner，Spring 容器启动完成后执行。
 * 幂等规则：每张表只在 count()==0（表为空）时写入，不会每次启动重复插入，
 * 也不会覆盖已有数据或清空表。
 * 初始化顺序严格为：分类 → 菜品 → 餐桌，因为菜品需要引用已保存的分类 ID。
 * 当前环境无演示数据时才会写入；生产或后续数据应由业务接口维护。
 */
@Component
public class DemoDataInitializer implements CommandLineRunner {

    private static final Logger log = LoggerFactory.getLogger(DemoDataInitializer.class);

    private final DishCategoryRepository dishCategoryRepository;
    private final DishRepository dishRepository;
    private final DiningTableRepository diningTableRepository;
    private final SalesOrderRepository salesOrderRepository;

    public DemoDataInitializer(DishCategoryRepository dishCategoryRepository,
                               DishRepository dishRepository,
                               DiningTableRepository diningTableRepository,
                               SalesOrderRepository salesOrderRepository) {
        this.dishCategoryRepository = dishCategoryRepository;
        this.dishRepository = dishRepository;
        this.diningTableRepository = diningTableRepository;
        this.salesOrderRepository = salesOrderRepository;
    }

    @Override
    @Transactional
    public void run(String... args) {
        // 第一步：分类（先写，菜品后面要引用它们的 ID）
        if (dishCategoryRepository.count() == 0) {
            DishCategory hot = saveCategory("热菜", 1);
            DishCategory staple = saveCategory("主食", 2);
            DishCategory drink = saveCategory("饮品", 3);
            log.info("已完成演示分类数据写入：热菜、主食、饮品");

            // 第二步：菜品（引用刚保存的分类）
            if (dishRepository.count() == 0) {
                saveDish(hot, "宫保鸡丁", "28.00", DishStatus.ON_SALE);
                saveDish(hot, "鱼香肉丝", "26.00", DishStatus.ON_SALE);
                saveDish(hot, "番茄炒蛋", "18.00", DishStatus.ON_SALE);
                saveDish(staple, "扬州炒饭", "16.00", DishStatus.ON_SALE);
                saveDish(staple, "米饭", "2.00", DishStatus.ON_SALE);
                saveDish(drink, "可乐", "6.00", DishStatus.ON_SALE);
                saveDish(drink, "酸梅汤", "8.00", DishStatus.OFF_SALE);
                log.info("已完成演示菜品数据写入：7 道菜品");
            }

            // 第三步：餐桌
            if (diningTableRepository.count() == 0) {
                saveTable("T01", 4, TableStatus.IDLE);
                // 第三天开始，DINING 必须由真实 OPEN 订单驱动，不能再制造“占用但没有订单”的假状态。
                saveTable("T02", 2, TableStatus.IDLE);
                saveTable("T03", 6, TableStatus.IDLE);
                log.info("已完成演示餐桌数据写入：T01、T02、T03");
            }
        } else {
            log.info("分类表已有数据，跳过演示数据初始化");
        }

        repairOrphanDiningTables();
    }

    private DishCategory saveCategory(String name, int sortNo) {
        DishCategory category = new DishCategory();
        category.setName(name);
        category.setSortNo(sortNo);
        category.setEnabled(true);
        return dishCategoryRepository.save(category);
    }

    private void saveDish(DishCategory category, String name, String salePrice, DishStatus status) {
        Dish dish = new Dish();
        dish.setCategory(category);
        dish.setName(name);
        // 用字符串构造 BigDecimal，避免 double 构造带来的精度误差
        dish.setSalePrice(new BigDecimal(salePrice));
        dish.setStatus(status);
        dish.setDescription(null);
        dishRepository.save(dish);
    }

    private void saveTable(String tableNo, int capacity, TableStatus status) {
        DiningTable table = new DiningTable();
        table.setTableNo(tableNo);
        table.setCapacity(capacity);
        table.setStatus(status);
        diningTableRepository.save(table);
    }

    /**
     * 修复第二天演示数据遗留的“DINING 但没有 OPEN 订单”状态。
     * 第三天起餐桌状态必须由真实订单驱动：没有未结账订单的占用餐桌无法恢复、结账或作废，
     * 因此在演示环境启动时将这种孤立餐桌安全恢复为 IDLE；真实 OPEN 订单对应的餐桌不会被修改。
     */
    private void repairOrphanDiningTables() {
        diningTableRepository.findAllByOrderByTableNoAsc().stream()
                .filter(table -> table.getStatus() == TableStatus.DINING)
                .filter(table -> salesOrderRepository
                        .findByTableIdAndStatus(table.getId(), OrderStatus.OPEN)
                        .isEmpty())
                .forEach(table -> {
                    table.setStatus(TableStatus.IDLE);
                    diningTableRepository.save(table);
                    log.warn("已将没有 OPEN 订单的餐桌 {} 从 DINING 修复为 IDLE", table.getTableNo());
                });
    }
}
