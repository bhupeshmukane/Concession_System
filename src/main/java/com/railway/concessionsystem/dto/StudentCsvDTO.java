package com.railway.concessionsystem.dto;

import com.opencsv.bean.CsvBindByName;
import lombok.Data;

@Data
public class StudentCsvDTO {

    @CsvBindByName
    private String id;

    @CsvBindByName
    private String name;

    @CsvBindByName
    private String dob;   // ✅ ADD THIS

    @CsvBindByName
    private String email;

    @CsvBindByName
    private String department;

    @CsvBindByName
    private String year;

    @CsvBindByName
    private String gender;

    @CsvBindByName
    private String category;

    @CsvBindByName
    private String phone;

    @CsvBindByName(column = "home_station")   // ✅ FIX
    private String homeStation;

    @CsvBindByName(column = "college_station") // ✅ FIX
    private String collegeStation;
}