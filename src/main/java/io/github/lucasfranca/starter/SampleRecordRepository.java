package io.github.lucasfranca.starter;
import org.springframework.data.jpa.repository.JpaRepository;
public interface SampleRecordRepository extends JpaRepository<SampleRecord, Long> {}
