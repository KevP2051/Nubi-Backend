package com.numi.modules.template.mapper;

import com.numi.modules.template.dto.TemplateItemResponse;
import com.numi.modules.template.dto.TemplateResponse;
import com.numi.modules.template.entity.Template;
import com.numi.modules.template.entity.TemplateItem;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.List;

@Component
public class TemplateMapper {

        public TemplateResponse toResponse(Template template) {
                List<TemplateItem> items = template.getItems();

                BigDecimal fixedTotal = items.stream()
                                .filter(TemplateItem::hasFixedAmount)
                                .map(TemplateItem::getAmount)
                                .reduce(BigDecimal.ZERO, BigDecimal::add);

                int requiringAmount = (int) items.stream()
                                .filter(i -> !i.hasFixedAmount())
                                .count();

                return new TemplateResponse(
                                template.getId(),
                                template.getName(),
                                template.getDescription(),
                                template.getIcon(),
                                items.stream().map(this::toItemResponse).toList(),
                                fixedTotal,
                                requiringAmount,
                                template.getCreatedAt(),
                                template.getUpdatedAt());
        }

        public TemplateResponse toSummaryResponse(Template template) {
                return new TemplateResponse(
                                template.getId(),
                                template.getName(),
                                template.getDescription(),
                                template.getIcon(),
                                List.of(),
                                BigDecimal.ZERO,
                                0,
                                template.getCreatedAt(),
                                template.getUpdatedAt());
        }

        public TemplateItemResponse toItemResponse(TemplateItem item) {
                return new TemplateItemResponse(
                                item.getId(),
                                item.getCategory().getId(),
                                item.getCategory().getName(),
                                item.getCategory().getIcon(),
                                item.getCategory().getColor(),
                                item.getType(),
                                item.getAmount(),
                                item.getDescription(),
                                item.getDayOfMonth(),
                                item.getSortOrder());
        }
}
