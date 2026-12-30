package com.erez.shortener.repository;

import com.erez.shortener.model.BlockedDomain;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface BlockedDomainRepository extends JpaRepository<BlockedDomain, String> {}
