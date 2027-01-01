package com.logis.auth.service;

import com.logis.wms.repository.OrderItemRepository;
import com.logis.wms.repository.InventoryRepository;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import java.util.Set;
import java.util.Comparator;
import com.logis.auth.dto.AccountCreateDto;
import com.logis.auth.dto.AccountResponseDto;
import com.logis.auth.dto.AccountUpdateDto;
import com.logis.auth.dto.RegisterDto;
import com.logis.auth.dto.SessionUser;
import com.logis.auth.entity.Account;
import com.logis.auth.repository.AccountRepository;
import com.logis.auth.enums.AccountRole;
import com.logis.auth.enums.AccountStatus;

import java.util.List;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional
public class AccountService {

    private static final PasswordEncoder ENCODER = new BCryptPasswordEncoder();
    private static final Set<String> DEFAULT_PASSWORDS = Set.of("admin1234", "client1234");
    private static final int MIN_PASSWORD = 8;

    private final AccountRepository accountRepository;
    private final InventoryRepository inventoryRepository;
    private final OrderItemRepository orderItemRepository;

    // ─────────────────────────────────────────────────────────────────────────
    // 인증
    // ─────────────────────────────────────────────────────────────────────────

    /**
     * 로그인: APPROVED 상태만 허용
     */
    @Transactional(readOnly = true)
    public SessionUser login(String username, String password) {
        Account account = accountRepository.findByUsername(username)
                .orElseThrow(() -> new IllegalArgumentException("아이디 또는 비밀번호가 올바르지 않습니다."));

        if (Boolean.TRUE.equals(account.getDeleted())) {
            throw new IllegalStateException("삭제된 계정입니다.");
        }

        if (!ENCODER.matches(password, account.getPassword())) {
            throw new IllegalArgumentException("아이디 또는 비밀번호가 올바르지 않습니다.");
        }

        if (account.getStatus() == AccountStatus.PENDING) {
            throw new IllegalStateException("관리자 승인 대기 중입니다. 승인 후 로그인 가능합니다.");
        }

        if (account.getStatus() == AccountStatus.REJECTED) {
            throw new IllegalStateException("승인이 거부된 계정입니다. 관리자에게 문의하세요.");
        }

        return new SessionUser(account.getId(), account.getUsername(), account.getRole(), account.getCompanyName(),
                DEFAULT_PASSWORDS.contains(password));
    }

    /**
     * 회원가입: 기본 상태 PENDING
     */
    public void register(RegisterDto dto) {
        if (accountRepository.existsByUsername(dto.getUsername())) {
            throw new IllegalArgumentException("이미 사용 중인 아이디입니다.");
        }
        Account account = new Account();
        account.setUsername(dto.getUsername());
        account.setPassword(encode(dto.getPassword()));
        account.setCompanyName(dto.getCompanyName());
        account.setRole(AccountRole.CLIENT);
        account.setStatus(AccountStatus.PENDING);
        accountRepository.save(account);
    }

    // ─────────────────────────────────────────────────────────────────────────
    // 승인 처리
    // ─────────────────────────────────────────────────────────────────────────

    // 계정을 승인 처리한다
    /**
     * 관리자가 계정 직접 생성
     */
    public void createAccount(AccountCreateDto dto) {
        String username = dto.getUsername() == null ? "" : dto.getUsername().trim();
        if (username.isEmpty()) {
            throw new IllegalArgumentException("아이디를 입력해주세요.");
        }
        if (accountRepository.existsByUsername(username)) {
            throw new IllegalArgumentException("이미 사용 중인 아이디입니다: " + username);
        }
        String password = dto.getPassword() == null ? "" : dto.getPassword().trim();
        if (password.isEmpty()) {
            throw new IllegalArgumentException("비밀번호를 입력해주세요.");
        }

        Account account = new Account();
        account.setUsername(username);
        account.setPassword(encode(password));

        String companyName = dto.getCompanyName();
        boolean shipper = !"ADMIN".equals(dto.getRole());
        if (shipper && (companyName == null || companyName.isBlank())) {
            throw new IllegalArgumentException("화주 계정은 회사명이 필요합니다.");
        }
        if (companyName != null && !companyName.isBlank()) {
            account.setCompanyName(companyName.trim());
        }

        account.setRole(AccountRole.valueOf(
                dto.getRole() != null && !dto.getRole().isBlank() ? dto.getRole() : "CLIENT"));
        account.setStatus(AccountStatus.valueOf(
                dto.getStatus() != null && !dto.getStatus().isBlank() ? dto.getStatus() : "APPROVED"));

        accountRepository.save(account);
    }

    /**
     * 계정 소프트 삭제 (ADMIN 전용)
     */
    public void deleteAccount(Long id, Long adminId) {
        Account account = findActiveAccount(id);
        if (id.equals(adminId)) throw new IllegalStateException("로그인한 본인 계정은 삭제할 수 없습니다.");
        if (inventoryRepository.sumQuantity(id) > 0) throw new IllegalStateException("재고가 남아 있는 화주는 삭제할 수 없습니다.");
        if (orderItemRepository.countOpenByAccount(id) > 0) throw new IllegalStateException("처리 중인 주문이 있는 화주는 삭제할 수 없습니다.");
        account.setDeleted(true);
    }

    // ─────────────────────────────────────────────────────────────────────────
    // 수정
    // ─────────────────────────────────────────────────────────────────────────

    /**
     * 계정 정보 수정 (ADMIN 전용)
     */
    public void updateAccount(Long id, AccountUpdateDto dto, Long adminId) {
        Account account = findActiveAccount(id);
        if (id.equals(adminId) && (!"ADMIN".equals(dto.getRole()) || !"APPROVED".equals(dto.getStatus())))
            throw new IllegalStateException("로그인한 본인의 역할과 상태는 바꿀 수 없습니다.");

        // 회사명
        if (dto.getCompanyName() != null) {
            String name = dto.getCompanyName().trim();
            account.setCompanyName(name.isEmpty() ? null : name);
        }
        // 권한
        if (dto.getRole() != null && !dto.getRole().isBlank()) {
            account.setRole(AccountRole.valueOf(dto.getRole()));
        }
        // 상태
        if (dto.getStatus() != null && !dto.getStatus().isBlank()) {
            account.setStatus(AccountStatus.valueOf(dto.getStatus()));
        }
    }

    // ─────────────────────────────────────────────────────────────────────────
    // 초기 관리자 생성 (앱 시작 시 호출 — 차후 삭제 필요)
    // ─────────────────────────────────────────────────────────────────────────

    // 상태·키워드 필터로 계정 목록을 페이징 조회한다 (AdminAccountController 전용)
    @Transactional(readOnly = true)
    public Page<AccountResponseDto> getAccounts(String keyword, String status, Pageable pageable) {
        AccountStatus accountStatus = (status != null && !status.isBlank())
                ? AccountStatus.valueOf(status)
                : null;
        String pattern = (keyword != null && !keyword.isBlank())
                ? "%" + keyword.trim().toLowerCase() + "%" : null;
        Page<Account> page = accountRepository.searchAccounts(accountStatus, pattern, pageable);
        return page.map(AccountResponseDto::from);
    }

    // 계정 상태를 문자열로 받아 enum으로 변환 후 저장한다
    public void changeStatus(Long id, String status, Long adminId) {
        if (id.equals(adminId)) throw new IllegalStateException("로그인한 본인의 상태는 바꿀 수 없습니다.");
        AccountStatus newStatus = AccountStatus.valueOf(status);
        findActiveAccount(id).setStatus(newStatus);
    }

    // 계정 역할을 문자열로 받아 enum으로 변환 후 저장한다
    public void changeRole(Long id, String role, Long adminId) {
        if (id.equals(adminId)) throw new IllegalStateException("로그인한 본인의 역할은 바꿀 수 없습니다.");
        AccountRole newRole = AccountRole.valueOf(role);
        findActiveAccount(id).setRole(newRole);
    }

    // 앱 최초 실행 시 관리자 계정이 없으면 생성한다
    public void createInitialAdmin(String username, String password) {
        if (!accountRepository.existsByUsername(username)) {
            Account admin = new Account();
            admin.setUsername(username);
            admin.setPassword(ENCODER.encode(password));
            admin.setRole(AccountRole.ADMIN);
            admin.setStatus(AccountStatus.APPROVED);
            accountRepository.save(admin);
        }
    }

    // ─────────────────────────────────────────────────────────────────────────

    // 삭제되지 않은 계정을 ID로 조회하고 없으면 예외를 던진다
    // 본인 비밀번호 변경
    public void changePassword(Long id, String current, String next) {
        Account account = findActiveAccount(id);
        if (current == null || !ENCODER.matches(current, account.getPassword()))
            throw new IllegalArgumentException("현재 비밀번호가 올바르지 않습니다.");
        account.setPassword(encode(next));
    }

    // 관리자가 다른 계정의 비밀번호를 다시 정한다
    public void resetPassword(Long id, String next) {
        findActiveAccount(id).setPassword(encode(next));
    }

    // 예전에 글자 그대로 저장된 비밀번호를 암호화한다 (서버 시작 때 실행, 이미 암호화된 것은 건너뜀)
    public int encryptPlainPasswords() {
        int count = 0;
        for (Account a : accountRepository.findAll()) {
            if (a.getPassword().startsWith("$2")) continue;
            a.setPassword(ENCODER.encode(a.getPassword()));
            count++;
        }
        return count;
    }

    // 상품·로케이션·주문·팔레트의 주인이 될 화주를 정한다. 화주는 항상 본인, 관리자는 선택한 화주다.
    @Transactional(readOnly = true)
    public Account resolveShipper(Long ownerId, Long requestedId) {
        Long id = ownerId != null ? ownerId : requestedId;
        if (id == null) throw new IllegalArgumentException("화주를 선택해 주세요.");
        Account account = findActiveAccount(id);
        if (account.getRole() != AccountRole.CLIENT || account.getStatus() != AccountStatus.APPROVED)
            throw new IllegalStateException("승인된 화주만 선택할 수 있습니다.");
        return account;
    }

    @Transactional(readOnly = true)
    public List<Account> getShippers() {
        return accountRepository.findByStatusAndDeletedFalse(AccountStatus.APPROVED).stream()
                .filter(a -> a.getRole() == AccountRole.CLIENT)
                .sorted(Comparator.comparing(Account::getDisplayName))
                .collect(Collectors.toList());
    }

    private String encode(String password) {
        if (password == null || password.trim().length() < MIN_PASSWORD)
            throw new IllegalArgumentException("비밀번호는 " + MIN_PASSWORD + "자 이상이어야 합니다.");
        if (DEFAULT_PASSWORDS.contains(password))
            throw new IllegalArgumentException("초기 비밀번호는 다시 쓸 수 없습니다.");
        return ENCODER.encode(password);
    }

    private Account findActiveAccount(Long id) {
        return accountRepository.findById(id)
                .filter(a -> Boolean.FALSE.equals(a.getDeleted()))
                .orElseThrow(() -> new IllegalArgumentException("계정을 찾을 수 없습니다: " + id));
    }
}
