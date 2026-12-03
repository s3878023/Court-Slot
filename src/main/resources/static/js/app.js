document.addEventListener("DOMContentLoaded", () => {
    const page = document.body.dataset.page;
    const renderers = {
        home: renderHome,
        login: renderLogin,
        register: renderRegister,
        facility: renderFacility,
        bookings: renderPlayerBookings,
        owner: renderOwner,
        chat: renderChat,
        profile: renderProfile
    };
    if (renderers[page]) {
        renderers[page]().catch(error => showNotice(error.message));
    }
});

async function renderHome() {
    const facilities = await api("/facilities");
    const cards = document.querySelector("#facility-cards");
    document.querySelector("#facility-count").textContent = `${facilities.length} facilities`;
    cards.innerHTML = facilities.length ? facilities.map((facility, index) => `
        <article class="card">
            <div class="card-art sport-${index % 3}">
                ${facility.previewImages?.length ? `<img class="facility-card-image" src="${escapeHtml(facility.previewImages[0].imageUrl)}" alt="">` : ""}
                ${facility.avatarUrl ? `<img class="facility-card-avatar" src="${escapeHtml(facility.avatarUrl)}" alt="">` : ""}
                <span class="sport-tag">${escapeHtml(facility.sport)}</span><span class="court-icon" aria-hidden="true">●</span>
            </div>
            <div class="card-content">
                <h3>${escapeHtml(facility.name)}</h3><p class="muted">${escapeHtml(facility.address)}</p>
                <div class="card-footer"><span><strong>$${escapeHtml(facility.hourlyRate)}</strong> <span class="muted">/ hour</span></span>
                    <a class="button small" href="/facilities/${facility.id}">Book court</a></div>
            </div>
        </article>`).join("") : '<div class="empty-state">No facilities are listed yet.</div>';
}

function renderLogin() {
    const form = document.querySelector("#auth-form");
    form.addEventListener("submit", async event => {
        event.preventDefault();
        const data = new FormData(form);
        try {
            const response = await api("/auth/login", {
                method: "POST",
                body: JSON.stringify({ email: data.get("email"), password: data.get("password") })
            });
            saveAuth(response);
            window.location.assign(response.role === "OWNER" ? "/owner" : "/my-bookings");
        } catch (error) {
            showNotice(error.message);
        }
    });
}

function renderRegister() {
    const form = document.querySelector("#auth-form");
    form.addEventListener("submit", async event => {
        event.preventDefault();
        const data = new FormData(form);
        try {
            const response = await api("/auth/register", {
                method: "POST",
                body: JSON.stringify({
                    email: data.get("email"),
                    password: data.get("password"),
                    role: data.get("role")
                })
            });
            saveAuth(response);
            window.location.assign(response.role === "OWNER" ? "/owner" : "/");
        } catch (error) {
            showNotice(error.message);
        }
    });
}

async function renderFacility() {
    const id = document.body.dataset.facilityId;
    const dateInput = document.querySelector("#booking-date");
    const initialDate = new URLSearchParams(location.search).get("date") || dateInput.value;
    dateInput.value = initialDate;
    const account = getAccount();
    const [facility, schedule] = await Promise.all([
        api(`/facilities/${id}`),
        api(`/facilities/${id}/schedule?date=${encodeURIComponent(initialDate)}`)
    ]);
    document.title = `${facility.name} | CourtSlot`;
    document.querySelector("#facility-name").textContent = facility.name;
    document.querySelector("#facility-sport").textContent = facility.sport;
    document.querySelector("#facility-address").textContent = facility.address;
    document.querySelector("#facility-rate").textContent = `$${facility.hourlyRate}`;
    const facilityArt = document.querySelector("#facility-art");
    const firstPreview = facility.previewImages?.[0]?.imageUrl;
    facilityArt.classList.toggle("has-facility-image", Boolean(firstPreview));
    facilityArt.style.backgroundImage = firstPreview
        ? `linear-gradient(0deg, rgba(20, 35, 27, .16), rgba(20, 35, 27, .16)), url("${firstPreview}")`
        : "";
    document.querySelector("#facility-avatar").innerHTML = facility.avatarUrl
        ? `<img src="${escapeHtml(facility.avatarUrl)}" alt="${escapeHtml(facility.name)} avatar">` : "";
    const gallery = document.querySelector("#facility-gallery");
    gallery.innerHTML = facility.previewImages?.length
        ? facility.previewImages.map((image, index) => `<img src="${escapeHtml(image.imageUrl)}"
            alt="${escapeHtml(facility.name)} photo ${index + 1}">`).join("")
        : "";
    gallery.hidden = !facility.previewImages?.length;
    document.querySelector("#facility-chat").href = `/facilities/${id}/chat`;
    document.querySelector("#facility-nav").innerHTML = account?.role === "OWNER"
        ? '<a href="/owner">Owner dashboard</a><a href="/profile">Profile</a>'
        : account?.role === "PLAYER" ? '<a href="/my-bookings">My bookings</a><a href="/profile">Profile</a>'
            : '<a href="/login">Log in</a>';

    document.querySelector("#facility-sport-label").textContent = facility.sport;
    document.querySelector("#facility-chat").hidden = account?.role === "OWNER";
    document.querySelector("#schedule-legend").innerHTML = `
        <span><i class="legend-swatch available-swatch"></i>Available</span>
        <span><i class="legend-swatch booked-swatch"></i>Booked / awaiting approval</span>
        ${account?.role === "PLAYER" ? '<span><i class="legend-swatch mine-swatch"></i>Your request or booking</span>' : ""}`;
    const grid = new Map(schedule.slots.map(slot => [`${slot.courtId}:${slot.hour}`, slot]));
    const body = document.querySelector("#timetable-body");
    const hours = Array.from({ length: 14 }, (_, index) => index + 8);
    body.innerHTML = facility.courts.map(court => `<tr><th scope="row">${escapeHtml(court.name)}</th>${
        hours.map(hour => {
            const slot = grid.get(`${court.id}:${hour}`);
            if (slot.status === "AVAILABLE" && account?.role === "PLAYER") {
                return `<td><label class="schedule-slot slot-available selectable-slot">
                    <input type="checkbox" name="slot" value="${court.id}:${hour}"><span>Select</span></label></td>`;
            }
            if (slot.status === "PAST") return `<td><span class="schedule-slot slot-past">Past</span></td>`;
            if (slot.status === "AVAILABLE") return `<td><span class="schedule-slot slot-available">Open</span></td>`;
            const mine = slot.status.startsWith("OWN_");
            const pending = slot.status.endsWith("PENDING");
            const css = mine ? "slot-mine" : pending ? "slot-pending" : "slot-booked";
            const text = mine ? (pending ? "Awaiting" : "Yours") : (pending ? "Pending" : "Booked");
            return `<td><span class="schedule-slot ${css}">${text}</span></td>`;
        }).join("")
    }</tr>`).join("");
    const form = document.querySelector("#booking-form");
    if (account?.role !== "PLAYER") {
        document.querySelector("#booking-submit").hidden = true;
    } else {
        if (!form.dataset.bound) {
            form.dataset.bound = "true";
            form.addEventListener("change", event => {
                const label = event.target.closest(".selectable-slot");
                if (label) label.classList.toggle("slot-selected", event.target.checked);
            });
            form.addEventListener("submit", async event => {
                event.preventDefault();
                const selected = [...form.querySelectorAll('input[name="slot"]:checked')].map(input => {
                    const [courtId, hour] = input.value.split(":").map(Number);
                    return { courtId, hour };
                });
                try {
                    await api(`/facilities/${id}/bookings`, {
                        method: "POST",
                        body: JSON.stringify({ date: dateInput.value, slots: selected })
                    });
                    window.location.assign("/my-bookings");
                } catch (error) {
                    showNotice(error.message);
                    if (error.message.includes("just booked")) await renderFacility();
                }
            });
        }
    }
}

async function renderPlayerBookings() {
    const account = requireRole("PLAYER");
    if (!account) return;
    const rows = await api("/bookings/mine");
    const table = document.querySelector("#booking-rows");
    document.querySelector("#bookings-empty").hidden = rows.length > 0;
    document.querySelector("#bookings-table").hidden = rows.length === 0;
    table.innerHTML = rows.map(booking => `<tr>
        <td>${escapeHtml(booking.facilityName)}<span class="muted table-subline">${escapeHtml(booking.courtName)}</span></td>
        <td>${escapeHtml(booking.date)}</td><td>${escapeHtml(booking.startTime.slice(0, 5))} - ${escapeHtml(
            `${String(Number(booking.startTime.slice(0, 2)) + 1).padStart(2, "0")}:00`)}</td>
        <td><span class="status-pill status-${booking.status.toLowerCase()}">${
            booking.status === "PENDING" ? "Awaiting approval" : booking.status === "APPROVED" ? "Approved" : "Declined"
        }</span></td>
        <td><a href="/facilities/${booking.facilityId}?date=${booking.date}">View timetable</a>
            <a class="table-chat-link" href="/facilities/${booking.facilityId}/chat">Chat with owner</a></td>
    </tr>`).join("");
}

async function renderOwner() {
    const account = requireRole("OWNER");
    if (!account) return;
    const [facilities, bookings] = await Promise.all([api("/owner/facilities"), api("/owner/bookings")]);
    const facilityContainer = document.querySelector("#owner-facilities");
    facilityContainer.innerHTML = facilities.length ? facilities.map(facility => {
        const bookedCourtIds = new Set(bookings.filter(booking => booking.facilityId === facility.id)
            .map(booking => booking.courtId));
        return `<article class="facility-management">
            <div class="facility-management-heading"><div><h3>${escapeHtml(facility.name)}</h3>
                <span class="muted">${escapeHtml(facility.sport)} · ${escapeHtml(facility.address)}</span></div>
                <a class="button small button-outline" href="/facilities/${facility.id}">View timetable</a></div>
            <div class="facility-image-management">
                <form class="facility-image-form" data-facility-image-form="${facility.id}"
                    data-saved-avatar-url="${escapeHtml(facility.avatarUrl || "")}">
                    <div class="facility-avatar-editor">
                        <div class="facility-avatar-preview">${facility.avatarUrl
                            ? `<img src="${escapeHtml(facility.avatarUrl)}" alt="${escapeHtml(facility.name)} avatar">`
                            : '<span aria-hidden="true">🏟</span>'}</div>
                        <div><h4>Facility avatar</h4>
                            <p class="muted">One image for this facility.</p>
                            <div class="facility-avatar-actions">
                                <label class="image-add-tile avatar-add-tile">
                                    <input type="file" name="avatar" accept="image/png,image/jpeg">
                                    <span class="image-add-icon" aria-hidden="true">+</span>
                                    <span>${facility.avatarUrl ? "Change" : "Add avatar"}</span>
                                </label>
                                ${facility.avatarUrl ? `<button class="link-button remove-button" data-remove-facility-avatar="${facility.id}" type="button">Remove avatar</button>` : ""}
                            </div>
                            <p class="selected-image-count muted" data-selected-avatar-name></p>
                        </div>
                    </div>
                    <div class="facility-gallery-editor">
                        <h4>Facility photos <span class="muted">(${facility.previewImages?.length || 0})</span></h4>
                        <p class="muted">Add up to 10 photos per upload. PNG/JPEG images must be 20 MB or smaller each.</p>
                        <div class="facility-image-previews">
                            ${(facility.previewImages || []).map((image, index) => `<div class="facility-preview-item">
                                <img src="${escapeHtml(image.imageUrl)}" alt="${escapeHtml(facility.name)} photo ${index + 1}">
                                ${image.id ? `<button class="image-remove-button" data-remove-facility-image="${facility.id}"
                                    data-image-id="${image.id}" type="button" aria-label="Remove photo ${index + 1}">×</button>` : ""}
                            </div>`).join("")}
                            <label class="image-add-tile gallery-add-tile">
                                <input type="file" name="previews" accept="image/png,image/jpeg" multiple>
                                <span class="image-add-icon" aria-hidden="true">+</span>
                                <span>Add photos</span>
                            </label>
                        </div>
                        <div class="selected-preview-images" data-selected-preview-images></div>
                        <p class="selected-image-count muted" data-selected-image-count></p>
                    </div>
                    <button class="button small button-outline" type="submit">Save image changes</button>
                </form>
            </div>
            <div class="court-list">${facility.courts.map(court => `<div class="court-management-row">
                <span>${escapeHtml(court.name)}</span>${bookedCourtIds.has(court.id)
                    ? '<span class="muted court-note">Has booking history</span>'
                    : `<button class="link-button remove-button" data-remove-court="${court.id}" type="button">Remove</button>`}
            </div>`).join("")}</div>
            <button class="button small button-outline" data-add-court="${facility.id}" type="button">+ Add a court</button>
        </article>`;
    }).join("") : '<div class="empty-state">You have not added a facility yet.</div>';
    facilityContainer.querySelectorAll("[data-add-court]").forEach(button => button.addEventListener("click", async () => {
        try {
            await api(`/owner/facilities/${button.dataset.addCourt}/courts`, { method: "POST" });
            await renderOwner();
        } catch (error) { showNotice(error.message); }
    }));
    facilityContainer.querySelectorAll("[data-remove-court]").forEach(button => button.addEventListener("click", async () => {
        try {
            await api(`/owner/courts/${button.dataset.removeCourt}`, { method: "DELETE" });
            await renderOwner();
        } catch (error) { showNotice(error.message); }
    }));
    facilityContainer.querySelectorAll("[data-facility-image-form]").forEach(form => form.addEventListener("submit", async event => {
        event.preventDefault();
        const data = new FormData(form);
        const avatar = data.get("avatar");
        const previews = data.getAll("previews").filter(image => image.size > 0);
        if (!avatar.size && previews.length === 0) {
            showNotice("Choose a new avatar or add at least one facility photo.");
            return;
        }
        if (previews.length > 10) {
            showNotice("Choose up to 10 facility photos per upload.");
            return;
        }
        const selectedImages = [avatar, ...previews].filter(image => image.size > 0);
        const oversizedImages = selectedImages.filter(image => image.size > 20 * 1024 * 1024);
        if (oversizedImages.length) {
            showNotice(`Each image must be 20 MB or smaller. Too large: ${
                oversizedImages.map(image => image.name).join(", ")
            }.`);
            return;
        }
        try {
            await api(`/owner/facilities/${form.dataset.facilityImageForm}/images`, { method: "POST", body: data });
            form.querySelectorAll("img").forEach(image => {
                if (image.src.startsWith("blob:")) URL.revokeObjectURL(image.src);
            });
            await renderOwner();
            showNotice("Facility images updated.", "success");
        } catch (error) {
            showNotice(error instanceof TypeError
                ? "The image upload connection failed. Check your connection and ensure each image is 20 MB or smaller."
                : error.message);
        }
    }));
    facilityContainer.querySelectorAll('input[name="avatar"]').forEach(input =>
        input.addEventListener("change", () => {
            const form = input.closest("form");
            const preview = form.querySelector(".facility-avatar-preview");
            const status = form.querySelector("[data-selected-avatar-name]");
            const currentImage = preview.querySelector("img");
            if (currentImage?.src.startsWith("blob:")) URL.revokeObjectURL(currentImage.src);
            const image = input.files[0];
            if (!image) {
                preview.innerHTML = form.dataset.savedAvatarUrl
                    ? `<img src="${escapeHtml(form.dataset.savedAvatarUrl)}" alt="Facility avatar">`
                    : '<span aria-hidden="true">🏟</span>';
                status.textContent = "";
                return;
            }
            preview.innerHTML = `<img src="${URL.createObjectURL(image)}" alt="Selected facility avatar preview">`;
            status.textContent = `Selected: ${image.name}`;
        }));
    facilityContainer.querySelectorAll('input[name="previews"]').forEach(input =>
        input.addEventListener("change", () => {
            const form = input.closest("form");
            const count = form.querySelector("[data-selected-image-count]");
            const gallery = form.querySelector("[data-selected-preview-images]");
            gallery.querySelectorAll("img").forEach(thumbnail => {
                if (thumbnail.src.startsWith("blob:")) URL.revokeObjectURL(thumbnail.src);
            });
            gallery.innerHTML = "";
            for (const image of input.files) {
                const tile = document.createElement("div");
                tile.className = "facility-preview-item pending-preview";
                const thumbnail = document.createElement("img");
                thumbnail.src = URL.createObjectURL(image);
                thumbnail.alt = `Selected photo: ${image.name}`;
                const label = document.createElement("span");
                label.className = "pending-preview-label";
                label.textContent = "Selected";
                tile.append(thumbnail, label);
                gallery.append(tile);
            }
            count.textContent = input.files.length
                ? `${input.files.length} new photo${input.files.length === 1 ? "" : "s"} selected. Save image changes to upload.`
                : "";
        }));
    facilityContainer.querySelectorAll("[data-remove-facility-avatar]").forEach(button =>
        button.addEventListener("click", async () => {
            try {
                await api(`/owner/facilities/${button.dataset.removeFacilityAvatar}/avatar`, { method: "DELETE" });
                await renderOwner();
                showNotice("Facility avatar removed.", "success");
            } catch (error) { showNotice(error.message); }
        }));
    facilityContainer.querySelectorAll("[data-remove-facility-image]").forEach(button => button.addEventListener("click", async () => {
        try {
            await api(`/owner/facilities/${button.dataset.removeFacilityImage}/images/${button.dataset.imageId}`, { method: "DELETE" });
            await renderOwner();
            showNotice("Facility photo removed.", "success");
        } catch (error) { showNotice(error.message); }
    }));
    document.querySelector("#pending-count").textContent = bookings.filter(item => item.status === "PENDING").length;
    document.querySelector("#owner-bookings-empty").hidden = bookings.length > 0;
    document.querySelector("#owner-bookings-table").hidden = bookings.length === 0;
    document.querySelector("#owner-booking-rows").innerHTML = bookings.map(booking => `<tr>
        <td>${escapeHtml(booking.facilityName)}<span class="muted table-subline">${escapeHtml(booking.courtName)}</span></td>
        <td>${escapeHtml(booking.player)}</td><td>${escapeHtml(booking.date)}</td>
        <td>${escapeHtml(booking.startTime.slice(0, 5))} - ${String(Number(booking.startTime.slice(0, 2)) + 1).padStart(2, "0")}:00</td>
        <td><span class="status-pill status-${booking.status.toLowerCase()}">${
            booking.status === "PENDING" ? "Awaiting" : booking.status === "APPROVED" ? "Approved" : "Declined"
        }</span></td><td><div class="table-actions">
            ${booking.status === "PENDING" ? `<button class="button small" data-decision="approve" data-id="${booking.id}">Approve</button>
            <button class="button small button-danger" data-decision="decline" data-id="${booking.id}">Decline</button>` : ""}
            <a href="/facilities/${booking.facilityId}/chat?player=${encodeURIComponent(booking.player)}">Chat</a>
        </div></td></tr>`).join("");
    document.querySelectorAll("[data-decision]").forEach(button => button.addEventListener("click", async () => {
        try {
            await api(`/owner/bookings/${button.dataset.id}/${button.dataset.decision}`, { method: "POST" });
            await renderOwner();
        } catch (error) { showNotice(error.message); }
    }));
    const facilityForm = document.querySelector("#facility-form");
    if (!facilityForm.dataset.bound) {
        facilityForm.dataset.bound = "true";
        facilityForm.addEventListener("submit", async event => {
            event.preventDefault();
            const data = new FormData(facilityForm);
            try {
                await api("/owner/facilities", {
                    method: "POST",
                    body: JSON.stringify({
                        name: data.get("name"), sport: data.get("sport"), address: data.get("address"),
                        hourlyRate: Number(data.get("hourlyRate")), courtCount: Number(data.get("courtCount"))
                    })
                });
                facilityForm.reset();
                await renderOwner();
                showNotice("Facility added.", "success");
            } catch (error) { showNotice(error.message); }
        });
    }
}

async function renderChat() {
    const account = requireRole(null);
    if (!account) return;
    const facilityId = document.body.dataset.facilityId;
    const player = new URLSearchParams(location.search).get("player");
    const [facility, messages] = await Promise.all([
        api(`/facilities/${facilityId}`),
        api(`/facilities/${facilityId}/chat${player ? `?player=${encodeURIComponent(player)}` : ""}`)
    ]);
    const conversation = account.role === "OWNER" ? player : facility.owner;
    document.querySelector("#chat-facility").textContent = facility.name;
    document.querySelector("#chat-facility-link").href = `/facilities/${facilityId}`;
    document.querySelector("#chat-facility-link").textContent = facility.name;
    document.querySelector("#chat-facility-link").insertAdjacentHTML("afterend", '<a href="/profile">Profile</a>');
    document.querySelector("#chat-conversation").textContent = `Conversation with ${conversation || "facility owner"}`;
    document.querySelector("#chat-back").href = account.role === "OWNER" ? "/owner" : `/facilities/${facilityId}`;
    const box = document.querySelector("#messages");
    box.innerHTML = messages.length ? messages.map(message => `<article class="message ${
        message.sender === account.username ? "mine" : ""
    }"><strong>${escapeHtml(message.sender)}</strong><p>${escapeHtml(message.content)}</p>
        <time>${escapeHtml(new Date(message.createdAt).toLocaleString())}</time></article>`).join("")
        : '<div class="empty-state">No messages yet. Say hello and ask about the facility.</div>';
    box.scrollTop = box.scrollHeight;
    const form = document.querySelector("#chat-form");
    if (!form.dataset.bound) {
        form.dataset.bound = "true";
        form.addEventListener("submit", async event => {
            event.preventDefault();
            const content = new FormData(form).get("content");
            try {
                await api(`/facilities/${facilityId}/chat`, {
                    method: "POST",
                    body: JSON.stringify({ player, content })
                });
                form.reset();
                await renderChat();
            } catch (error) { showNotice(error.message); }
        });
    }
}

async function renderProfile() {
    const account = requireRole(null);
    if (!account) return;
    const profile = await api("/account/profile");
    document.querySelector("#profile-username").textContent = profile.username;
    const avatar = document.querySelector("#profile-avatar");
    if (profile.avatarUrl) {
        avatar.src = profile.avatarUrl;
        avatar.hidden = false;
    }
    document.querySelector("#profile-date-of-birth").value = profile.dateOfBirth || "";
    document.querySelector("#profile-gender").value = profile.gender || "";
    const profileForm = document.querySelector("#profile-form");
    profileForm.addEventListener("submit", async event => {
        event.preventDefault();
        const data = new FormData(profileForm);
        try {
            const updated = await api("/account/profile", {
                method: "PUT",
                body: JSON.stringify({
                    dateOfBirth: data.get("dateOfBirth") || null,
                    gender: data.get("gender") || null
                })
            });
            document.querySelector("#profile-date-of-birth").value = updated.dateOfBirth || "";
            document.querySelector("#profile-gender").value = updated.gender || "";
            showNotice("Profile updated.", "success");
        } catch (error) { showNotice(error.message); }
    });
    const avatarForm = document.querySelector("#avatar-form");
    avatarForm.addEventListener("submit", async event => {
        event.preventDefault();
        const image = new FormData(avatarForm).get("image");
        if (!image.size) {
            showNotice("Choose an avatar image.");
            return;
        }
        try {
            const updated = await api("/account/avatar", {
                method: "POST",
                body: new FormData(avatarForm)
            });
            avatar.src = updated.avatarUrl;
            avatar.hidden = false;
            avatarForm.reset();
            showNotice("Avatar updated.", "success");
        } catch (error) { showNotice(error.message); }
    });
    document.querySelector("#remove-avatar").hidden = !profile.avatarUrl;
    document.querySelector("#remove-avatar").addEventListener("click", async () => {
        try {
            await api("/account/avatar", { method: "DELETE" });
            avatar.removeAttribute("src");
            avatar.hidden = true;
            document.querySelector("#remove-avatar").hidden = true;
            showNotice("Avatar removed.", "success");
        } catch (error) { showNotice(error.message); }
    });
}
