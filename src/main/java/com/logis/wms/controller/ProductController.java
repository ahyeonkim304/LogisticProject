package com.logis.wms.controller;

import com.logis.auth.dto.SessionUser;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import com.logis.wms.dto.product.ProductRequestDto;
import com.logis.wms.dto.product.ProductResponseDto;
import com.logis.wms.service.ProductService;
import java.util.List;
import javax.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/products")
@RequiredArgsConstructor
public class ProductController {

    private final ProductService productService;

    @GetMapping
    public ResponseEntity<Page<ProductResponseDto>> getProducts(@RequestParam(required = false) String keyword, @RequestParam(required = false) Long accountId, @PageableDefault(size = 20, sort = "id", direction = Sort.Direction.DESC) Pageable pageable, @SessionAttribute("user") SessionUser user) {
        return ResponseEntity.ok(productService.getProducts(keyword, user.scope(accountId), pageable));
    }

    @GetMapping("/all")
    public ResponseEntity<List<ProductResponseDto>> getAllProducts(@RequestParam(required = false) Long accountId, @SessionAttribute("user") SessionUser user) {
        return ResponseEntity.ok(productService.getAllProducts(user.scope(accountId)));
    }

    @PostMapping
    public ResponseEntity<ProductResponseDto> create(@Valid @RequestBody ProductRequestDto dto, @SessionAttribute("user") SessionUser user) {
        return ResponseEntity.ok(productService.createProduct(dto, user.ownerId()));
    }

    @PutMapping("/{id}")
    public ResponseEntity<ProductResponseDto> update(@PathVariable Long id, @Valid @RequestBody ProductRequestDto dto, @SessionAttribute("user") SessionUser user) {
        return ResponseEntity.ok(productService.updateProduct(id, dto, user.ownerId()));
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(@PathVariable Long id, @SessionAttribute("user") SessionUser user) {
        productService.deleteProduct(id, user.ownerId());
        return ResponseEntity.noContent().build();
    }

}
