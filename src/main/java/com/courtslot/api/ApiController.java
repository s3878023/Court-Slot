package com.courtslot.api;

import com.courtslot.domain.AppUser;
import com.courtslot.domain.Booking;
import com.courtslot.domain.ChatMessage;
import com.courtslot.domain.Court;
import com.courtslot.domain.Facility;
import com.courtslot.domain.FacilityImage;
import com.courtslot.repository.AppUserRepository;
import com.courtslot.repository.BookingRepository;
import com.courtslot.repository.ChatMessageRepository;
import com.courtslot.repository.CourtRepository;
import com.courtslot.repository.FacilityImageRepository;
import com.courtslot.repository.FacilityRepository;
import com.courtslot.security.JwtTokenService;
import com.courtslot.service.BookingService;
import com.courtslot.service.ImageStorageService;
import com.courtslot.service.OwnerFacilityService;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

@RestController
@RequestMapping("/api/v1")
public class ApiController {
    private final AppUserRepository users;
    private final FacilityRepository facilities;
    private final FacilityImageRepository facilityImages;
    private final CourtRepository courts;
    private final BookingRepository bookings;
    private final ChatMessageRepository messages;
    private final PasswordEncoder passwordEncoder;
    private final JwtTokenService tokens;
    private final BookingService bookingService;
    private final OwnerFacilityService ownerFacilityService;
    private final ImageStorageService imageStorage;

    public ApiController(AppUserRepository users, FacilityRepository facilities,
                         FacilityImageRepository facilityImages, CourtRepository courts,
                         BookingRepository bookings, ChatMessageRepository messages,
                         PasswordEncoder passwordEncoder, JwtTokenService tokens,
                         BookingService bookingService, OwnerFacilityService ownerFacilityService,
                         ImageStorageService imageStorage) {
        this.users = users;
        this.facilities = facilities;
        this.facilityImages = facilityImages;
        this.courts = courts;
        this.bookings = bookings;
        this.messages = messages;
        this.passwordEncoder = passwordEncoder;
        this.tokens = tokens;
        this.bookingService = bookingService;
        this.ownerFacilityService = ownerFacilityService;
        this.imageStorage = imageStorage;
    }

    @PostMapping("/auth/register")
    public AuthResponse register(@Valid @RequestBody RegisterRequest request) {
        tokens.validateConfiguration();
        String username = request.email().trim().toLowerCase(Locale.ROOT);
        if (users.existsById(username)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "An account with that email already exists.");
        }
        AppUser user = users.save(new AppUser(username, passwordEncoder.encode(request.password()), request.role()));
        return new AuthResponse(tokens.issueToken(user), user.getUsername(), user.getRole());
    }

    @PostMapping("/auth/login")
    public AuthResponse login(@Valid @RequestBody LoginRequest request) {
        String username = request.email().trim().toLowerCase(Locale.ROOT);
        AppUser user = users.findById(username)
                .filter(account -> passwordEncoder.matches(request.password(), account.getPassword()))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid email or password."));
        return new AuthResponse(tokens.issueToken(user), user.getUsername(), user.getRole());
    }

    @GetMapping("/auth/me")
    public AccountResponse currentAccount(Authentication authentication) {
        AppUser user = currentUser(authentication);
        return accountResponse(user);
    }

    @GetMapping("/account/profile")
    public AccountResponse profile(Authentication authentication) {
        return accountResponse(currentUser(authentication));
    }

    @PutMapping("/account/profile")
    public AccountResponse updateProfile(@Valid @RequestBody ProfileRequest request, Authentication authentication) {
        if (request.dateOfBirth() != null && request.dateOfBirth().isAfter(LocalDate.now())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Date of birth cannot be in the future.");
        }
        AppUser user = currentUser(authentication);
        user.setDateOfBirth(request.dateOfBirth());
        user.setGender(request.gender());
        return accountResponse(users.save(user));
    }

    @PostMapping(value = "/account/avatar", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public AccountResponse uploadAvatar(@RequestParam("image") MultipartFile image, Authentication authentication) {
        AppUser user = currentUser(authentication);
        String oldUrl = user.getAvatarUrl();
        user.setAvatarUrl(imageStorage.store(image));
        AppUser saved = users.save(user);
        imageStorage.delete(oldUrl);
        return accountResponse(saved);
    }

    @DeleteMapping("/account/avatar")
    public AccountResponse removeAvatar(Authentication authentication) {
        AppUser user = currentUser(authentication);
        String oldUrl = user.getAvatarUrl();
        user.setAvatarUrl(null);
        AppUser saved = users.save(user);
        imageStorage.delete(oldUrl);
        return accountResponse(saved);
    }

    @GetMapping("/facilities")
    public List<FacilityResponse> listFacilities() {
        return facilities.findAll().stream().map(this::facilityResponse).toList();
    }

    @GetMapping("/facilities/{facilityId}")
    public FacilityResponse getFacility(@PathVariable("facilityId") Long facilityId) {
        return facilityResponse(findFacility(facilityId));
    }

    @GetMapping("/facilities/{facilityId}/schedule")
    public ScheduleResponse schedule(@PathVariable("facilityId") Long facilityId,
                                     @RequestParam(name = "date", required = false) LocalDate date,
                                     Authentication authentication) {
        Facility facility = findFacility(facilityId);
        LocalDate scheduleDate = date == null ? LocalDate.now() : date;
        Map<String, ScheduleSlot> occupied = bookings.findByFacilityIdAndDateOrderByStartTime(
                        facilityId, scheduleDate).stream()
                .filter(booking -> booking.getStatus() != Booking.Status.DECLINED && booking.getCourt() != null)
                .collect(java.util.stream.Collectors.toMap(
                        booking -> booking.getCourt().getId() + ":" + booking.getStartTime().getHour(),
                        booking -> {
                            boolean own = authentication != null
                                    && booking.getPlayer().getUsername().equals(authentication.getName());
                            String status = own ? "OWN_" + booking.getStatus().name() : "BOOKED";
                            return new ScheduleSlot(own ? booking.getId() : null, booking.getCourt().getId(),
                                    booking.getStartTime().getHour(), status);
                        }, (existing, duplicate) -> existing));
        LocalDate today = LocalDate.now();
        int currentHour = LocalTime.now().getHour();
        List<ScheduleSlot> slots = courts.findAllByFacilityIdOrderByIdAsc(facilityId).stream()
                .flatMap(court -> java.util.stream.IntStream.rangeClosed(
                                BookingService.FIRST_BOOKING_HOUR, BookingService.LAST_BOOKING_HOUR)
                        .mapToObj(hour -> occupied.getOrDefault(court.getId() + ":" + hour,
                                new ScheduleSlot(null, court.getId(), hour,
                                        scheduleDate.isBefore(today)
                                                || scheduleDate.equals(today) && hour <= currentHour
                                                ? "PAST" : "AVAILABLE"))))
                .toList();
        return new ScheduleResponse(facilityId, scheduleDate, slots);
    }

    @PostMapping("/facilities/{facilityId}/bookings")
    @Transactional
    public List<BookingResponse> requestBookings(@PathVariable("facilityId") Long facilityId,
                                                  @Valid @RequestBody BookingRequest request,
                                                  Authentication authentication) {
        List<BookingService.RequestedSlot> selections = request.slots() == null ? null
                : request.slots().stream()
                .map(slot -> slot == null ? null : new BookingService.RequestedSlot(slot.courtId(), slot.hour()))
                .toList();
        return bookingService.requestBookings(facilityId, authentication.getName(), request.date(), selections)
                .stream().map(this::bookingResponse).toList();
    }

    @GetMapping("/bookings/mine")
    @Transactional(readOnly = true)
    public List<BookingResponse> myBookings(Authentication authentication) {
        requireRole(authentication, AppUser.Role.PLAYER);
        return bookings.findByPlayerUsernameOrderByDateAscStartTimeAsc(authentication.getName())
                .stream().map(this::bookingResponse).toList();
    }

    @GetMapping("/owner/facilities")
    public List<FacilityResponse> ownerFacilities(Authentication authentication) {
        requireRole(authentication, AppUser.Role.OWNER);
        return facilities.findByOwnerUsername(authentication.getName()).stream().map(this::facilityResponse).toList();
    }

    @PostMapping("/owner/facilities")
    public FacilityResponse createFacility(@Valid @RequestBody CreateFacilityRequest request,
                                           Authentication authentication) {
        return facilityResponse(ownerFacilityService.create(authentication.getName(), request.name(),
                request.sport(), request.address(), request.hourlyRate(), request.courtCount()));
    }

    @PostMapping("/owner/facilities/{facilityId}/courts")
    public CourtResponse addCourt(@PathVariable("facilityId") Long facilityId, Authentication authentication) {
        return courtResponse(ownerFacilityService.addCourt(facilityId, authentication.getName()));
    }

    @PostMapping(value = "/owner/facilities/{facilityId}/images", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @Transactional
    public FacilityResponse uploadFacilityImages(@PathVariable("facilityId") Long facilityId,
                                                 @RequestParam(name = "avatar", required = false) MultipartFile avatar,
                                                 @RequestParam(name = "previews", required = false)
                                                     List<MultipartFile> previews,
                                                 @RequestParam(name = "preview", required = false)
                                                     MultipartFile legacyPreview,
                                                 Authentication authentication) {
        requireRole(authentication, AppUser.Role.OWNER);
        Facility facility = facilities.findByIdForUpdate(facilityId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Facility not found."));
        if (!facility.getOwner().getUsername().equals(authentication.getName())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "You can only manage your own facilities.");
        }
        List<MultipartFile> selectedPreviews = previews == null ? new java.util.ArrayList<>()
                : new java.util.ArrayList<>(previews);
        if (legacyPreview != null && !legacyPreview.isEmpty()) {
            selectedPreviews.add(legacyPreview);
        }
        if (selectedPreviews.size() > 10) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Upload up to 10 preview images at a time.");
        }
        if ((avatar == null || avatar.isEmpty()) && selectedPreviews.stream().allMatch(MultipartFile::isEmpty)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Choose a facility avatar or preview image.");
        }
        String oldAvatar = facility.getAvatarUrl();
        if (avatar != null && !avatar.isEmpty()) {
            facility.setAvatarUrl(imageStorage.store(avatar));
        }
        Facility saved = facilities.save(facility);
        if (!Objects.equals(oldAvatar, saved.getAvatarUrl())) {
            imageStorage.delete(oldAvatar);
        }
        for (MultipartFile image : selectedPreviews) {
            if (!image.isEmpty()) {
                facilityImages.save(new FacilityImage(saved, imageStorage.store(image)));
            }
        }
        return facilityResponse(saved);
    }

    @DeleteMapping("/owner/facilities/{facilityId}/avatar")
    @Transactional
    public FacilityResponse removeFacilityAvatar(@PathVariable("facilityId") Long facilityId,
                                                 Authentication authentication) {
        requireRole(authentication, AppUser.Role.OWNER);
        Facility facility = facilities.findByIdForUpdate(facilityId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Facility not found."));
        if (!facility.getOwner().getUsername().equals(authentication.getName())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "You can only manage your own facilities.");
        }
        String oldUrl = facility.getAvatarUrl();
        facility.setAvatarUrl(null);
        Facility saved = facilities.save(facility);
        imageStorage.delete(oldUrl);
        return facilityResponse(saved);
    }

    @DeleteMapping("/owner/facilities/{facilityId}/images/{imageId}")
    @Transactional
    public FacilityResponse removeFacilityImage(@PathVariable("facilityId") Long facilityId,
                                                @PathVariable("imageId") Long imageId,
                                                Authentication authentication) {
        requireRole(authentication, AppUser.Role.OWNER);
        Facility facility = facilities.findByIdForUpdate(facilityId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Facility not found."));
        if (!facility.getOwner().getUsername().equals(authentication.getName())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "You can only manage your own facilities.");
        }
        FacilityImage image = facilityImages.findById(imageId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Preview image not found."));
        if (!image.getFacility().getId().equals(facilityId)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Preview image not found.");
        }
        String imageUrl = image.getImageUrl();
        facilityImages.delete(image);
        imageStorage.delete(imageUrl);
        return facilityResponse(facility);
    }

    @DeleteMapping("/owner/facilities/{facilityId}/images")
    @Transactional
    public FacilityResponse removeLegacyFacilityImage(@PathVariable("facilityId") Long facilityId,
                                                      @RequestParam(name = "type") FacilityImageType type,
                                                      Authentication authentication) {
        requireRole(authentication, AppUser.Role.OWNER);
        Facility facility = facilities.findByIdForUpdate(facilityId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Facility not found."));
        if (!facility.getOwner().getUsername().equals(authentication.getName())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "You can only manage your own facilities.");
        }
        if (type == FacilityImageType.AVATAR) {
            String oldUrl = facility.getAvatarUrl();
            facility.setAvatarUrl(null);
            facilities.save(facility);
            imageStorage.delete(oldUrl);
        } else {
            FacilityImage firstImage = facilityImages.findAllByFacilityIdOrderByIdAsc(facilityId).stream()
                    .findFirst()
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Preview image not found."));
            String imageUrl = firstImage.getImageUrl();
            facilityImages.delete(firstImage);
            imageStorage.delete(imageUrl);
        }
        return facilityResponse(facility);
    }

    @DeleteMapping("/owner/courts/{courtId}")
    public Map<String, String> removeCourt(@PathVariable("courtId") Long courtId, Authentication authentication) {
        ownerFacilityService.removeCourt(courtId, authentication.getName());
        return Map.of("message", "Court removed.");
    }

    @GetMapping("/owner/bookings")
    @Transactional(readOnly = true)
    public List<BookingResponse> ownerBookings(Authentication authentication) {
        requireRole(authentication, AppUser.Role.OWNER);
        return bookings.findByFacilityOwnerUsernameOrderByDateAscStartTimeAsc(authentication.getName())
                .stream().map(this::bookingResponse).toList();
    }

    @PostMapping("/owner/bookings/{bookingId}/approve")
    @Transactional
    public BookingResponse approveBooking(@PathVariable("bookingId") Long bookingId, Authentication authentication) {
        requireRole(authentication, AppUser.Role.OWNER);
        return bookingResponse(bookingService.changeStatus(
                bookingId, authentication.getName(), Booking.Status.APPROVED));
    }

    @PostMapping("/owner/bookings/{bookingId}/decline")
    @Transactional
    public BookingResponse declineBooking(@PathVariable("bookingId") Long bookingId, Authentication authentication) {
        requireRole(authentication, AppUser.Role.OWNER);
        return bookingResponse(bookingService.changeStatus(
                bookingId, authentication.getName(), Booking.Status.DECLINED));
    }

    @GetMapping("/facilities/{facilityId}/chat")
    public List<ChatResponse> chat(@PathVariable("facilityId") Long facilityId,
                                   @RequestParam(name = "player", required = false) String player,
                                   Authentication authentication) {
        Facility facility = findFacility(facilityId);
        String playerUsername = conversationPlayer(facility, player, authentication);
        return messages.findByFacilityIdAndPlayerUsernameOrderByCreatedAtAsc(facilityId, playerUsername)
                .stream().map(message -> new ChatResponse(message.getId(), message.getSender().getUsername(),
                        message.getContent(), message.getCreatedAt())).toList();
    }

    @PostMapping("/facilities/{facilityId}/chat")
    public ChatResponse sendMessage(@PathVariable("facilityId") Long facilityId,
                                    @Valid @RequestBody ChatRequest request,
                                    Authentication authentication) {
        Facility facility = findFacility(facilityId);
        String playerUsername = conversationPlayer(facility, request.player(), authentication);
        AppUser player = users.findById(playerUsername)
                .filter(user -> user.getRole() == AppUser.Role.PLAYER)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Player account not found."));
        AppUser sender = users.findById(authentication.getName()).orElseThrow();
        ChatMessage message = messages.save(new ChatMessage(
                facility, player, sender, request.content().trim()));
        return new ChatResponse(message.getId(), sender.getUsername(), message.getContent(), message.getCreatedAt());
    }

    private String conversationPlayer(Facility facility, String requestedPlayer, Authentication authentication) {
        String playerUsername;
        if (hasRole(authentication, AppUser.Role.OWNER)) {
            if (!facility.getOwner().getUsername().equals(authentication.getName())) {
                throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                        "You can only access conversations for your facilities.");
            }
            if (requestedPlayer == null || requestedPlayer.isBlank()) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Specify the player for this conversation.");
            }
            playerUsername = requestedPlayer;
        } else {
            requireRole(authentication, AppUser.Role.PLAYER);
            playerUsername = authentication.getName();
        }
        return playerUsername;
    }

    private Facility findFacility(Long id) {
        return facilities.findWithOwnerById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Facility not found."));
    }

    private AppUser currentUser(Authentication authentication) {
        return users.findById(authentication.getName())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Account not found."));
    }

    private AccountResponse accountResponse(AppUser user) {
        return new AccountResponse(user.getUsername(), user.getRole(), user.getDateOfBirth(),
                user.getGender(), user.getAvatarUrl());
    }

    private FacilityResponse facilityResponse(Facility facility) {
        return new FacilityResponse(facility.getId(), facility.getName(), facility.getSport(),
                facility.getAddress(), facility.getHourlyRate(), facility.getAvatarUrl(),
                facilityPreviewImages(facility),
                courts.findAllByFacilityIdOrderByIdAsc(facility.getId()).stream().map(this::courtResponse).toList());
    }

    private List<FacilityPreviewImageResponse> facilityPreviewImages(Facility facility) {
        List<FacilityPreviewImageResponse> previews = facilityImages
                .findAllByFacilityIdOrderByIdAsc(facility.getId()).stream()
                .map(image -> new FacilityPreviewImageResponse(image.getId(), image.getImageUrl()))
                .collect(java.util.stream.Collectors.toCollection(java.util.ArrayList::new));
        String legacyPreviewUrl = facility.getPreviewImageUrl();
        if (legacyPreviewUrl != null && !legacyPreviewUrl.isBlank()
                && previews.stream().noneMatch(image -> image.imageUrl().equals(legacyPreviewUrl))) {
            previews.add(0, new FacilityPreviewImageResponse(null, legacyPreviewUrl));
        }
        return List.copyOf(previews);
    }

    private CourtResponse courtResponse(Court court) {
        return new CourtResponse(court.getId(), court.getName());
    }

    private BookingResponse bookingResponse(Booking booking) {
        return new BookingResponse(booking.getId(), booking.getFacility().getId(), booking.getFacility().getName(),
                booking.getCourt() == null ? null : booking.getCourt().getId(),
                booking.getCourt() == null ? null : booking.getCourt().getName(),
                booking.getPlayer().getUsername(), booking.getDate(), booking.getStartTime(), booking.getStatus());
    }

    private boolean hasRole(Authentication authentication, AppUser.Role role) {
        return authentication != null && authentication.getAuthorities().stream()
                .anyMatch(authority -> authority.getAuthority().equals("ROLE_" + role.name()));
    }

    private void requireRole(Authentication authentication, AppUser.Role role) {
        if (!hasRole(authentication, role)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "This account cannot access that resource.");
        }
    }

    public record RegisterRequest(@NotBlank @Email @Size(max = 120) String email,
                                  @NotBlank @Size(min = 8, max = 64) String password,
                                  @NotNull AppUser.Role role) {
    }

    public record LoginRequest(@NotBlank @Email @Size(max = 120) String email, @NotBlank String password) {
    }

    public record AuthResponse(String accessToken, String tokenType, String username, AppUser.Role role) {
        public AuthResponse(String accessToken, String username, AppUser.Role role) {
            this(accessToken, "Bearer", username, role);
        }
    }

    public record AccountResponse(String username, AppUser.Role role, LocalDate dateOfBirth,
                                  AppUser.Gender gender, String avatarUrl) {
    }

    public record ProfileRequest(LocalDate dateOfBirth, AppUser.Gender gender) {
    }

    public record CourtResponse(Long id, String name) {
    }

    public record FacilityResponse(Long id, String name, String sport, String address, BigDecimal hourlyRate,
                                   String avatarUrl, List<FacilityPreviewImageResponse> previewImages,
                                   List<CourtResponse> courts) {
    }

    public record FacilityPreviewImageResponse(Long id, String imageUrl) {
    }

    public enum FacilityImageType {
        AVATAR, PREVIEW
    }

    public record ScheduleSlot(Long bookingId, Long courtId, int hour, String status) {
    }

    public record ScheduleResponse(Long facilityId, LocalDate date, List<ScheduleSlot> slots) {
    }

    public record SlotRequest(@NotNull Long courtId, @NotNull Integer hour) {
    }

    public record BookingRequest(@NotNull LocalDate date,
                                 @NotNull @Size(min = 1, max = 50) List<@NotNull @Valid SlotRequest> slots) {
    }

    public record BookingResponse(Long id, Long facilityId, String facilityName, Long courtId, String courtName,
                                  String player, LocalDate date, LocalTime startTime, Booking.Status status) {
    }

    public record CreateFacilityRequest(@NotBlank @Size(max = 120) String name,
                                        @NotBlank @Size(max = 60) String sport,
                                        @NotBlank @Size(max = 240) String address,
                                        @NotNull BigDecimal hourlyRate,
                                        @jakarta.validation.constraints.Min(1)
                                        @jakarta.validation.constraints.Max(100) int courtCount) {
    }

    public record ChatRequest(@Size(max = 120) String player,
                              @NotBlank @Size(max = 2000) String content) {
    }

    public record ChatResponse(Long id, String sender, String content, java.time.LocalDateTime createdAt) {
    }
}
