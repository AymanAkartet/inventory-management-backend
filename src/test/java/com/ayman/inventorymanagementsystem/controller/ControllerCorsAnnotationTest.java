package com.ayman.inventorymanagementsystem.controller;

import org.junit.jupiter.api.Test;
import org.springframework.web.bind.annotation.CrossOrigin;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class ControllerCorsAnnotationTest {

    @Test
    void existingBusinessControllersRetainApprovedCrossOriginAnnotation() {
        List<Class<?>> controllers = List.of(
                CategoryController.class,
                CustomerController.class,
                DashboardController.class,
                ProductController.class,
                PurchaseController.class,
                ReportController.class,
                SaleController.class,
                StockMovementController.class,
                SupplierController.class
        );

        for (Class<?> controller : controllers) {
            CrossOrigin crossOrigin =
                    controller.getAnnotation(CrossOrigin.class);

            assertThat(crossOrigin)
                    .as(controller.getSimpleName())
                    .isNotNull();
            assertThat(crossOrigin.origins())
                    .as(controller.getSimpleName())
                    .containsExactly("http://localhost:5173");
            assertThat(crossOrigin.originPatterns())
                    .as(controller.getSimpleName())
                    .isEmpty();
        }
    }

    @Test
    void authControllerDoesNotDeclareControllerLevelCrossOrigin() {
        assertThat(AuthController.class.getAnnotation(CrossOrigin.class))
                .isNull();
    }

    @Test
    void personalSettingsControllerDoesNotDeclareControllerLevelCrossOrigin() {
        assertThat(PersonalSettingsController.class.getAnnotation(CrossOrigin.class))
                .isNull();
    }
}
