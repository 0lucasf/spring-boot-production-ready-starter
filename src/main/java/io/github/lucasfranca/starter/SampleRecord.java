package io.github.lucasfranca.starter;
import jakarta.persistence.*;
@Entity
public class SampleRecord {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(nullable = false)
    private String name;
    @Version
    private Long version;
    protected SampleRecord() {}
    public SampleRecord(String name) { this.name = name; }
    public Long getId() { return id; }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public Long getVersion() { return version; }
}
