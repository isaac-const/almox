package dev.almox.web;

import dev.almox.common.DomainException;
import java.util.function.Supplier;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Component;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

/** Utilitários das telas: dados do usuário em todas as páginas e execução de ações com mensagem de retorno. */
@ControllerAdvice(basePackages = "dev.almox.web")
public class UiSupport {

    @ModelAttribute
    void common(Model model, Authentication auth) {
        if (auth != null && auth.isAuthenticated()) {
            boolean admin = auth.getAuthorities().stream().anyMatch(a -> a.getAuthority().equals("ROLE_ADMIN"));
            boolean operator = admin || auth.getAuthorities().stream().anyMatch(a -> a.getAuthority().equals("ROLE_OPERATOR"));
            model.addAttribute("me", auth.getName());
            model.addAttribute("canAdmin", admin);
            model.addAttribute("canOperate", operator);
            model.addAttribute("roleLabel", admin ? "Administrador" : operator ? "Operador" : "Somente leitura");
        }
    }

    /** Roda a ação; sucesso ou erro de negócio viram mensagem na próxima tela. */
    public static String run(RedirectAttributes ra, String okMessage, String redirect, Supplier<Object> action) {
        try {
            action.get();
            ra.addFlashAttribute("ok", okMessage);
        } catch (DomainException e) {
            ra.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:" + redirect;
    }
}
