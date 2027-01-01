package com.logis.wms.dto.product;

import javax.validation.constraints.Min;
import javax.validation.constraints.NotBlank;
import javax.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class ProductRequestDto {

    private Long accountId;

    @NotBlank(message = "SKU는 필수입니다.")
    private String sku;

    @NotBlank(message = "상품명은 필수입니다.")
    private String name;

    @Size(max = 100, message = "바코드는 100자 이하로 입력해 주세요.")
    private String barcode;

    private String category;

    private String unit;

    private String description;

    @Min(value = 0, message = "안전 재고는 0 이상이어야 합니다.")
    private Integer safetyStock;
}
