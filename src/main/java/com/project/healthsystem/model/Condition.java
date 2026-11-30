package com.project.healthsystem.model;

import com.project.healthsystem.model.abstractions.BasicEntityAbstraction;
import jakarta.persistence.*;
import lombok.Data;
import lombok.NoArgsConstructor;

@Entity
@Table(name = "tb_condition")
@Data
@NoArgsConstructor
public class Condition extends BasicEntityAbstraction {
    @Column(name = "specification", length = 1000)
    private String specification;

}
