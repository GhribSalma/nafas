package com.royaume.backend.Controller;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

@Controller
public class SpaController {

    @GetMapping({
        "/planning",
        "/connexion",
        "/inscription",
        "/mot-de-passe-oublie",
        "/reinitialiser-mot-de-passe",
        "/mon-compte",
        "/admin",
        "/admin/planning",
        "/admin/cours",
        "/admin/coachs",
        "/admin/clientes"
    })
    public String serveAngular() {
        return "forward:/index.html";
    }
}