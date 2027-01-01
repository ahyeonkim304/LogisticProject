package com.logis.wms.dto.order;

import javax.validation.constraints.Size;
import java.util.ArrayList;
import java.util.List;
import javax.validation.Valid;
import javax.validation.constraints.NotBlank;
import javax.validation.constraints.NotEmpty;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class OrderCreateDto {

    private Long accountId;

    @NotBlank(message = "고객명을 입력해 주세요.")
    @Size(max = 100, message = "고객명은 100자까지 입력할 수 있습니다.")
    private String customerName;
    @Size(max = 500, message = "메모는 500자까지 입력할 수 있습니다.")
    private String memo;

    @NotEmpty(message = "상품을 1개 이상 담아 주세요.")
    @Valid
    private List<OrderItemDto> items = new ArrayList<>();
}
