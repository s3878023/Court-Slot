package com.courtslot.web;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;

import java.time.LocalDate;

@Controller
public class WebController {
    @GetMapping("/")
    public String home() {
        return "home";
    }

    @GetMapping("/login")
    public String login(@RequestParam(name = "registered", required = false) String registered, Model model) {
        model.addAttribute("registered", registered != null);
        return "login";
    }

    @GetMapping("/register")
    public String register() {
        return "register";
    }

    @GetMapping("/profile")
    public String profile() {
        return "profile";
    }

    @GetMapping("/facilities/{id}")
    public String facility(@PathVariable("id") Long id,
                           @RequestParam(name = "date", required = false) LocalDate date, Model model) {
        model.addAttribute("facilityId", id);
        model.addAttribute("date", date == null ? LocalDate.now() : date);
        return "facility";
    }

    @GetMapping("/my-bookings")
    public String playerBookings() {
        return "my-bookings";
    }

    @GetMapping("/owner")
    public String ownerDashboard() {
        return "owner";
    }

    @GetMapping("/facilities/{id}/chat")
    public String chat(@PathVariable("id") Long id,
                       @RequestParam(name = "player", required = false) String player, Model model) {
        model.addAttribute("facilityId", id);
        model.addAttribute("playerUsername", player == null ? "" : player);
        return "chat";
    }
}
