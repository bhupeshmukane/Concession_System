package com.railway.concessionsystem.controller;

import com.railway.concessionsystem.model.Application;
import com.railway.concessionsystem.repository.ApplicationRepository;
import com.railway.concessionsystem.service.ConcessionPrintService;

import org.springframework.http.*;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.*;

/**
 * PHASE 1/2 CHANGE: was previously fully public (permitAll(), no session
 * check at all) - anyone with an application ID could generate and download
 * that student's printed concession certificate PDF. Now staff/admin only.
 */
@RestController
@RequestMapping("/api/print")
@PreAuthorize("hasAnyRole('STAFF','ADMIN')")
public class PrintController {

    private final ApplicationRepository repo;

    public PrintController(ApplicationRepository repo) {
        this.repo = repo;
    }

    @GetMapping("/{id}")
    public ResponseEntity<byte[]> printSingle(@PathVariable Long id) throws Exception {

        Application app = repo.findById(id).orElseThrow();

        List<Application> list = List.of(app);

        ConcessionPrintService service = new ConcessionPrintService();

        byte[] pdf = service.generateForms(list);

        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_PDF)
                .body(pdf);
    }

    @PostMapping("/batch")
    public ResponseEntity<byte[]> printBatch(@RequestBody List<Long> ids) throws Exception {

        List<Application> apps = repo.findAllById(ids);

        ConcessionPrintService service = new ConcessionPrintService();

        byte[] pdf = service.generateForms(apps);

        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_PDF)
                .body(pdf);
    }
}