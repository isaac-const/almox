package dev.almox.web;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

@Controller
public class LoginUi {
    @GetMapping("/login")
    String login() {
        return "login";
    }
}
