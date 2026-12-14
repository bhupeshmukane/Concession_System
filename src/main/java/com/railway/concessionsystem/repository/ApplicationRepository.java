package com.railway.concessionsystem.repository;

import com.railway.concessionsystem.model.Application;
import com.railway.concessionsystem.model.ApplicationStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.springframework.data.repository.query.Param;

@Repository
public interface ApplicationRepository extends JpaRepository<Application, Long> {

    // ===============================
    // BASIC STUDENT QUERIES
    // ===============================

    List<Application> findByStudent_Id(String studentId);

    List<Application> findByStudent_IdAndStatus(
            String studentId,
            ApplicationStatus status
    );

    Optional<Application> findByStudent_IdAndStatusAndValidUntilAfter(
            String studentId,
            ApplicationStatus status,
            LocalDate date
    );

    List<Application> findByStatusAndValidUntilBefore(
            ApplicationStatus status,
            LocalDate date
    );

    List<Application> findByStudent_IdAndConcessionType(
            String studentId,
            String concessionType
    );

    List<Application> findByStudent_IdAndStatusInOrderByIssueDateDesc(
            String studentId,
            List<ApplicationStatus> statuses
    );

    // ===============================
    // STATUS QUERIES
    // ===============================

    List<Application> findByStatus(ApplicationStatus status);

    long countByStatus(ApplicationStatus status);

    // ===============================
    // CERTIFICATE RANGE FILTER
    // ===============================

    boolean existsByCurrentCertificateNo(String certificateNo);

    List<Application> findByCurrentCertificateNoBetween(
            String startCertificate,
            String endCertificate
    );

    List<Application> findByCurrentCertificateNoStartingWithAndStatus(
        String certificateStart,
        ApplicationStatus status
);

    // ===============================
    // DEPARTMENT FILTERING
    // ===============================

    List<Application> findByStudent_Department(String department);

    List<Application> findByStudent_DepartmentIn(List<String> departments);

    @Query("SELECT a FROM Application a JOIN a.student s WHERE UPPER(s.department) IN :departments")
    List<Application> findByStudentDepartmentInUpper(@Param("departments") List<String> departments);

    // ===============================
    // NEW METHOD FOR CSV REPORT
    // ===============================

    List<Application> findByStudent_DepartmentInAndStatus(
            List<String> departments,
            ApplicationStatus status
    );

    // ===============================
    // DISTINCT DEPARTMENTS
    // ===============================

    
    
    // ===============================
// GET LAST ISSUED CERTIFICATE
// ===============================
Optional<Application> findTopByStudent_IdAndCurrentCertificateNoIsNotNullOrderByIssueDateDesc(String studentId);

}