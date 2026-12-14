package com.railway.concessionsystem.repository;

import com.railway.concessionsystem.model.StudentOtp;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDateTime;
import java.util.Optional;

public interface StudentOtpRepository extends JpaRepository<StudentOtp, Long> {

    Optional<StudentOtp> findTopByStudentIdOrderByIdDesc(String studentId);

    // PHASE 2 PART 2: used to enforce "max 3 OTP requests within 5 minutes"
    long countByStudentIdAndCreatedAtAfter(String studentId, LocalDateTime since);
}