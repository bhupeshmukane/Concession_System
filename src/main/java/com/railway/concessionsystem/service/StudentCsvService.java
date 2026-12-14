package com.railway.concessionsystem.service;

import com.opencsv.bean.CsvToBean;
import com.opencsv.bean.CsvToBeanBuilder;
import com.railway.concessionsystem.dto.StudentCsvDTO;
import com.railway.concessionsystem.model.Student;
import com.railway.concessionsystem.repository.StudentRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.InputStreamReader;
import java.io.Reader;
import java.time.LocalDate;
import java.util.List;

@Service
public class StudentCsvService {

    @Autowired
    private StudentRepository studentRepository;

    public String uploadStudents(MultipartFile file) {

        int success = 0;
        int failed = 0;

        try (Reader reader = new InputStreamReader(file.getInputStream())) {

            CsvToBean<StudentCsvDTO> csvToBean = new CsvToBeanBuilder<StudentCsvDTO>(reader)
                    .withType(StudentCsvDTO.class)
                    .withIgnoreLeadingWhiteSpace(true)
                    .build();

            List<StudentCsvDTO> list = csvToBean.parse();

            for (StudentCsvDTO dto : list) {

                // 🔥 Duplicate check (email)
                if (studentRepository.existsByEmail(dto.getEmail())) {
                    failed++;
                    continue;
                }

                try {
                    Student student = new Student();

                    student.setId(dto.getId());
                    student.setName(dto.getName());
                    student.setDob(LocalDate.parse(dto.getDob()));
                    student.setEmail(dto.getEmail());
                    student.setDepartment(dto.getDepartment());
                    student.setYear(dto.getYear());
                    student.setGender(dto.getGender());
                    student.setCategory(dto.getCategory());
                    student.setPhone(dto.getPhone());
                    student.setHomeStation(dto.getHomeStation());
                    student.setCollegeStation(dto.getCollegeStation());

                    studentRepository.save(student);
                    success++;

                } catch (Exception e) {
                    failed++;
                }
            }

        } catch (Exception e) {
            throw new RuntimeException("CSV processing failed: " + e.getMessage());
        }

        return "Uploaded: " + success + ", Failed: " + failed;
    }
}