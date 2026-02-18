package demo.summaryextractor.persistence;

import org.springframework.data.jpa.repository.JpaRepository;

public interface DownloadedLinkRepository extends JpaRepository<DownloadedLink, Long> {

    boolean existsByUrlHash(String urlHash);
}