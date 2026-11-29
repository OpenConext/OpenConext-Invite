package invite.repository;

import invite.model.Organisation;
import invite.model.Role;
import invite.model.RoleOption;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.jpa.repository.QueryRewriter;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;
import java.util.Optional;

@Repository
public interface RoleRepository extends JpaRepository<Role, Long>, QueryRewriter {

    @Modifying
    @Query(value = "DELETE FROM roles WHERE id = ?1", nativeQuery = true)
    @Transactional(isolation = Isolation.SERIALIZABLE)
    void deleteRoleById(Long id);


    @Query(value = "SELECT *, (SELECT COUNT(*) FROM user_roles ur WHERE ur.role_id=r.id) as userRoleCount " +
            "FROM roles r WHERE MATCH (name, description) against (?1  IN BOOLEAN MODE) AND id > 0 LIMIT ?2",
            nativeQuery = true)
    List<Role> search(String keyWord, int limit);

    @Query(value = """
            SELECT *,
                (SELECT COUNT(*) FROM user_roles ur WHERE ur.role_id=r.id) as userRoleCount
            FROM roles r
            """,
            countQuery = """
                    SELECT COUNT(r.id) FROM roles r
                    """,
            queryRewriter = RoleRepository.class,
            nativeQuery = true)
    Page<Role> searchByPage(Pageable pageable);

    @Query(value = """
            SELECT *,
                (SELECT COUNT(*) FROM user_roles ur WHERE ur.role_id=r.id) as userRoleCount
            FROM roles r WHERE MATCH (name, description) against (?1 IN BOOLEAN MODE)
            """,
            countQuery = """
                    SELECT COUNT(r.id) FROM roles r WHERE MATCH (name, description) against (?1 IN BOOLEAN MODE)
                    """,
            queryRewriter = RoleRepository.class,
            nativeQuery = true)
    Page<Role> searchByPageWithKeyword(String keyword, Pageable pageable);

    @Query(value = """
            SELECT *,
                (SELECT COUNT(*) FROM user_roles ur WHERE ur.role_id=r.id) as userRoleCount
            FROM roles r WHERE 
            UPPER(r.name) LIKE ?1 or UPPER(r.description) LIKE ?1                               
            """,
            countQuery = """
                    SELECT COUNT(r.id) FROM roles r WHERE 
                    UPPER(r.name) LIKE ?1 or UPPER(r.description) LIKE ?1                                                                            
                    """,
            queryRewriter = RoleRepository.class,
            nativeQuery = true)
    Page<Role> searchByPageWithStrictSearch(String keyword, Pageable pageable);

    @Query(value = """
            SELECT *,
                (SELECT COUNT(*) FROM user_roles ur WHERE ur.role_id=r.id) AS userRoleCount
            FROM roles r WHERE r.organization_guid = ?1
            """,
            countQuery = """
                    SELECT COUNT(r.id) FROM roles r WHERE r.organization_guid = ?1
                    """,
            queryRewriter = RoleRepository.class,
            nativeQuery = true)
    Page<Role> searchByPageAndOrganizationGUID(String organizationGUID, Pageable pageable);

    @Query(value = """
            SELECT r.id AS role_id, a.manage_id AS manage_id, a.manage_type AS manage_type
            FROM applications a INNER JOIN application_usages au ON au.application_id = a.id
            INNER JOIN roles r ON au.role_id = r.id WHERE r.id IN ?1
            """,
            nativeQuery = true)
    List<Map<String, Object>> findApplications(List<Long> roleIdentifiers);

    @Query(value = """
            SELECT r.name as name, r.description as description, r.urn as urn FROM roles r
                WHERE r.crm_role_id IS NULL AND r.organization_guid = ?1
            """,
            nativeQuery = true)
    List<Map<String, String>> summary(String organizationGUID);

    String ROLE_OPTION_FIELDS = """
            invite.model.RoleOption(r.id, r.name, r.description, r.crmRoleId, r.organizationGUID,
                r.defaultExpiryDays, r.defaultExpiryDate, r.enforceEmailEquality, r.eduIDOnly,
                r.requestedAuthnContext, r.overrideSettingsAllowed, r.notifyInviter)
            """;

    @Query(value = "SELECT new " + ROLE_OPTION_FIELDS + " FROM roles r")
    List<RoleOption> findAllRoleOptions();

    @Query(value = "SELECT new " + ROLE_OPTION_FIELDS + " FROM roles r WHERE r.organizationGUID = ?1")
    List<RoleOption> findRoleOptionsByOrganizationGUID(String organizationGUID);

    @Query(value = "SELECT DISTINCT new " + ROLE_OPTION_FIELDS +
            " FROM roles r JOIN r.applicationUsages au WHERE au.application.manageId IN ?1")
    List<RoleOption> findRoleOptionsByManageIdIn(List<String> manageIdentifiers);

    List<Role> findByApplicationUsagesApplicationManageId(String manageId);

    List<Role> findByApplicationUsagesApplicationManageIdIn(List<String> manageIdentifiers);

    List<Role> findByOrganizationGUIDAndApplicationUsagesApplicationManageId(String organizationGUID, String manageId);

    List<Role> findByOrganizationGUID(String organizationGUID);

    Optional<Role> findByName(String name);

    Optional<Role> findByCrmRoleIdAndOrganisation(String crmRoleId, Organisation organisation);

    List<Role> findByCrmRoleId(String crmRoleId);

    List<Role> findByCrmRoleName(String crmRoleName);

    @Query(value = "SELECT r.id, r.name from roles r", nativeQuery = true)
    List<Map<String, Object>> fetchAllRoles();

    @Query(value = "SELECT r.id, r.name from roles r where r.organization_guid = ?1", nativeQuery = true)
    List<Map<String, Object>> fetchAllRolesByOrganizanGUID(String organizationGuid);

    List<Role> findByCrmRoleIdIsNotNull();

    Optional<Role> findByUrn(String urn);

    @Override
    default String rewrite(String query, Sort sort) {
        Sort.Order userRoleCount = sort.getOrderFor("userRoleCount");
        if (userRoleCount != null) {
            //Spring cannot sort on aggregated columns
            return query.replace(" order by r.userRoleCount", " order by userRoleCount");
        }
        return query;
    }

}
