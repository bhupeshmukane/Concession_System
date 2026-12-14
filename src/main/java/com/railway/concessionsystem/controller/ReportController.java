package com.railway.concessionsystem.controller;

import com.railway.concessionsystem.model.Application;
import com.railway.concessionsystem.model.ApplicationStatus;
import com.railway.concessionsystem.model.Staff;
import com.railway.concessionsystem.repository.ApplicationRepository;
import com.railway.concessionsystem.repository.StaffRepository;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import org.apache.poi.ss.usermodel.*;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import java.io.ByteArrayOutputStream;

import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.stream.Collectors;

/**
 * PHASE 1/2 CHANGE: staff-only reporting endpoints. Session-attribute checks
 * replaced with @PreAuthorize + JWT; CORS moved to SecurityConfig (Phase 7).
 */
@RestController
@RequestMapping("/api/reports")
@PreAuthorize("hasAnyRole('STAFF','ADMIN')")
public class ReportController {

    @Autowired
    private ApplicationRepository applicationRepository;

    @Autowired
    private StaffRepository staffRepository;

    // ==========================
    // Generate CSV report (ONLY ISSUED + DEPARTMENT FILTERED)
    // ==========================
    @GetMapping("/applications/csv")
    public ResponseEntity<String> generateApplicationsCSV(Authentication authentication) {

        // 1️⃣+2️⃣ Get staff (authentication already guaranteed by @PreAuthorize + JWT filter)
        Staff staff = staffRepository.findByEmail(authentication.getName())
                .orElseThrow(() -> new RuntimeException("Staff not found"));

        // 3️⃣ Allowed departments
        List<String> allowedDepartments;

        if ("IT".equalsIgnoreCase(staff.getDepartment())) {
            allowedDepartments = List.of("FEIT", "SEIT", "TEIT", "BEIT");
        } else if ("MECH".equalsIgnoreCase(staff.getDepartment())) {
            allowedDepartments = List.of("FEMECH", "SEMECH", "TEMECH", "BEMECH");
        } else {
            throw new RuntimeException("Unsupported staff department");
        }

        // 4️⃣ Fetch ONLY ISSUED applications
        List<Application> applications =
                applicationRepository.findByStudent_DepartmentInAndStatus(allowedDepartments,ApplicationStatus.ISSUED);

        // 5️⃣ CSV builder
        StringWriter csvWriter = new StringWriter();

        csvWriter.append(
                "SR NO,CERTIFICATE NO,DATE,NAME,SEX,DOB,CONCESSION TYPE,FROM,TO,ADDRESS,CATEGORY\n"
        );

        int srNo = 1;

        DateTimeFormatter dateFormatter = DateTimeFormatter.ofPattern("dd-MM-yyyy");

        for (Application app : applications) {

            csvWriter.append(String.valueOf(srNo++)).append(",");

            csvWriter.append(
                    app.getCurrentCertificateNo() != null ? app.getCurrentCertificateNo() : ""
            ).append(",");

            csvWriter.append(
                    app.getIssueDate() != null ? app.getIssueDate().format(dateFormatter) : ""
            ).append(",");

            csvWriter.append(escapeCsv(app.getStudentName())).append(",");

            csvWriter.append(
                    app.getStudent().getGender() != null ? app.getStudent().getGender() : ""
            ).append(",");

            csvWriter.append(
                    app.getStudentDob() != null ? app.getStudentDob().format(DateTimeFormatter.ofPattern("dd-MM-yyyy")) : ""
            ).append(",");

            csvWriter.append(
                    app.getConcessionType() != null ? app.getConcessionType().toString() : ""
            ).append(",");

            csvWriter.append(escapeCsv(app.getRouteFrom())).append(",");

            csvWriter.append(escapeCsv(app.getRouteTo())).append(",");

            csvWriter.append(
                    app.getStudent().getId() != null
                            ? escapeCsv(app.getStudent().getId())
                            : ""
            ).append("\n");
        }

        return ResponseEntity.ok()
                .header("Content-Type", "text/csv")
                .header("Content-Disposition", "attachment; filename=railway_concession_report.csv")
                .body(csvWriter.toString());
    }

    @GetMapping("/applications/csv-filtered")
public ResponseEntity<String> generateFilteredCSV(
        @RequestParam String certificateStart,
        Authentication authentication
) {

    // Authentication already guaranteed by @PreAuthorize + JWT filter.
    // Fetch applications
    List<Application> applications =
            applicationRepository.findByCurrentCertificateNoStartingWithAndStatus(
                    certificateStart,
                    ApplicationStatus.ISSUED
            );

    StringWriter csvWriter = new StringWriter();

    csvWriter.append(
        "SR NO,CERTIFICATE NO,DATE,NAME,SEX,DOB,CONCESSION TYPE,FROM,TO,ADDRESS,CATEGORY\n"
        );

    int srNo = 1;

    for (Application app : applications) {

    csvWriter.append(String.valueOf(srNo++)).append(",");

    csvWriter.append(
            app.getCurrentCertificateNo() != null ? app.getCurrentCertificateNo() : ""
    ).append(",");

    csvWriter.append(
            app.getIssueDate() != null
                    ? app.getIssueDate().toLocalDate().format(DateTimeFormatter.ofPattern("dd-MM-yyyy"))
                    : ""
    ).append(",");

    // NAME
    csvWriter.append(escapeCsv(app.getStudentName())).append(",");

    // SEX
    csvWriter.append(
            app.getGender() != null ? app.getGender() : ""
    ).append(",");

    // DOB
    csvWriter.append(
            app.getStudentDob() != null
                    ? app.getStudentDob().format(DateTimeFormatter.ofPattern("dd-MM-yyyy"))
                    : ""
    ).append(",");

    // CONCESSION TYPE
    String concession = "";

        if (app.getConcessionType() != null) {
        concession = app.getConcessionType().toString();
        }

        if (app.getConcessionClass() != null) {
        concession += " (" + app.getConcessionClass() + ")";
        }

    csvWriter.append(concession).append(",");

    // FROM
    csvWriter.append(escapeCsv(app.getRouteFrom())).append(",");

    // TO
    csvWriter.append(escapeCsv(app.getRouteTo())).append(",");

    // ADDRESS
    csvWriter.append(
            app.getAddress() != null ? escapeCsv(app.getAddress()) : ""
    ).append(",");

    // CATEGORY
    csvWriter.append(
            app.getCategory() != null ? app.getCategory() : ""
    ).append("\n");
}
    return ResponseEntity.ok()
            .header("Content-Type", "text/csv")
            .header("Content-Disposition", "attachment; filename=filtered_applications.csv")
            .body(csvWriter.toString());
}

    // ==========================
    // CSV Safety
    // ==========================
    private String escapeCsv(String value) {
        if (value == null) return "";

        if (value.contains(",") || value.contains("\"") || value.contains("\n")) {
            return "\"" + value.replace("\"", "\"\"") + "\"";
        }

        return value;
    }


    @GetMapping("/applications/excel")
public ResponseEntity<byte[]> generateExcel(
        @RequestParam(required = false) String certificateStart,
        @RequestParam(required = false) String certificateEnd,
        Authentication authentication
) {

    // Authentication already guaranteed by @PreAuthorize + JWT filter.

    // 📊 Fetch ISSUED applications
    List<Application> applications =
            applicationRepository.findAll();

    applications = applications.stream()
            .filter(this::isReportableApplication)
            .filter(app -> isCertificateInRange(app, certificateStart, certificateEnd))
            .collect(Collectors.toList());

    try {
        Workbook workbook = new XSSFWorkbook();
        Sheet sheet = workbook.createSheet("Report");

       // ================= HEADER STYLING =================
CellStyle centerBoldStyle = workbook.createCellStyle();
Font boldFont = workbook.createFont();

boldFont.setBold(true);
boldFont.setFontHeightInPoints((short) 12);

centerBoldStyle.setFont(boldFont);
centerBoldStyle.setAlignment(HorizontalAlignment.CENTER);

// ================= DYNAMIC VALUES =================
LocalDate now = LocalDate.now();
String month = now.getMonth().toString();   // MARCH
int year = now.getYear();

// You can later make this dynamic from DB
String collegeName = "TERNA ENGINEERING COLLEGE, NERUL, NAVI MUMBAI";

// ================= HEADER ROWS =================

// Row 0 → STATEMENT
Row row0 = sheet.createRow(0);
Cell cell0 = row0.createCell(0);
cell0.setCellValue("STATEMENT - M-03");
cell0.setCellStyle(centerBoldStyle);
sheet.addMergedRegion(new CellRangeAddress(0, 0, 0, 10));

// Row 1 → PROFORMA
Row row1 = sheet.createRow(1);
Cell cell1 = row1.createCell(0);
cell1.setCellValue("REVISED PROFORMA FOR SEASON STATEMENT");
cell1.setCellStyle(centerBoldStyle);
sheet.addMergedRegion(new CellRangeAddress(1, 1, 0, 10));

// Row 2 → MONTH LINE (DYNAMIC)
Row row2 = sheet.createRow(2);
Cell cell2 = row2.createCell(0);
cell2.setCellValue("CONCESSION CERTIFICATE ISSUED DURING " + month + " " + year);
cell2.setCellStyle(centerBoldStyle);
sheet.addMergedRegion(new CellRangeAddress(2, 2, 0, 10));

// Row 3 → COLLEGE NAME
Row row3 = sheet.createRow(3);
Cell cell3 = row3.createCell(0);
cell3.setCellValue("NAME OF THE EDUCATION INSTITUTION: " + collegeName);
cell3.setCellStyle(centerBoldStyle);
sheet.addMergedRegion(new CellRangeAddress(3, 3, 0, 10));

// Row 4 → RAILWAY LINE
Row row4 = sheet.createRow(4);
Cell cell4 = row4.createCell(0);
cell4.setCellValue("CENTRAL RAILWAY");
cell4.setCellStyle(centerBoldStyle);
sheet.addMergedRegion(new CellRangeAddress(4, 4, 0, 10));

// Row 5 → EMPTY SPACE
sheet.createRow(5);

        // 📌 Table Header
        Row headerRow = sheet.createRow(6);

        String[] headers = {
            "SR NO","CERTIFICATE NO","DATE","NAME","SEX",
            "DOB","CONCESSION TYPE","FROM","TO","ADDRESS","CATEGORY"
        };

        for (int i = 0; i < headers.length; i++) {
            headerRow.createCell(i).setCellValue(headers[i]);
        }

        // 📌 Data
        int rowNum = 7;

        DateTimeFormatter formatter = DateTimeFormatter.ofPattern("dd-MM-yyyy");

        for (Application app : applications) {

            Row row = sheet.createRow(rowNum++);

            row.createCell(0).setCellValue(rowNum - 7);

            row.createCell(1).setCellValue(app.getCurrentCertificateNo());

            row.createCell(2).setCellValue(
                    app.getIssueDate() != null
                            ? app.getIssueDate().toLocalDate().format(formatter)
                            : ""
            );

            row.createCell(3).setCellValue(app.getStudentName());
            row.createCell(4).setCellValue(app.getGender());

            row.createCell(5).setCellValue(
                    app.getStudentDob() != null
                            ? app.getStudentDob().format(formatter)
                            : ""
            );

            // 🔥 TYPE + CLASS
            String concession = "";
            if (app.getConcessionType() != null) {
                concession = app.getConcessionType().toString();
                if (app.getConcessionClass() != null) {
                    concession += " (" + app.getConcessionClass() + ")";
                }
            }

            row.createCell(6).setCellValue(concession);

            row.createCell(7).setCellValue(app.getRouteFrom());
            row.createCell(8).setCellValue(app.getRouteTo());
            row.createCell(9).setCellValue(app.getAddress());
            row.createCell(10).setCellValue(app.getCategory());
        }

        // 🔥 Auto size columns
        for (int i = 0; i < headers.length; i++) {
            sheet.autoSizeColumn(i);
        }

        ByteArrayOutputStream out = new ByteArrayOutputStream();
        workbook.write(out);
        workbook.close();

        return ResponseEntity.ok()
                .header("Content-Disposition", "attachment; filename=report.xlsx")
                .header("Content-Type", "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet")
                .body(out.toByteArray());

    } catch (Exception e) {
        throw new RuntimeException("Excel generation failed");
    }
}

private List<String> getAllowedDepartments(Staff staff) {
    if ("IT".equalsIgnoreCase(staff.getDepartment())) {
        return List.of("FEIT", "SEIT", "TEIT", "BEIT");
    }

    if ("MECH".equalsIgnoreCase(staff.getDepartment())) {
        return List.of("FEMECH", "SEMECH", "TEMECH", "BEMECH");
    }

    throw new RuntimeException("Unsupported staff department");
}

private boolean isReportableApplication(Application app) {
    return app.getStatus() == ApplicationStatus.ISSUED
            || !normalizeCertificate(app.getCurrentCertificateNo()).isEmpty();
}

private boolean isCertificateInRange(Application app, String certificateStart, String certificateEnd) {
    String start = normalizeCertificate(certificateStart);
    String end = normalizeCertificate(certificateEnd);

    if (start.isEmpty() && end.isEmpty()) {
        return true;
    }

    String certificateNo = normalizeCertificate(app.getCurrentCertificateNo());
    if (certificateNo.isEmpty()) {
        return false;
    }

    if (!start.isEmpty() && certificateNo.compareTo(start) < 0) {
        return false;
    }

    return end.isEmpty() || certificateNo.compareTo(end) <= 0;
}

private String normalizeCertificate(String value) {
    return value == null ? "" : value.trim().toUpperCase();
}

private byte[] errorBytes(String message) {
    return message.getBytes(StandardCharsets.UTF_8);
}
}
