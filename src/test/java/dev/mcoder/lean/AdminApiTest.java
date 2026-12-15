package dev.mcoder.lean;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.notNullValue;
import static org.hamcrest.Matchers.nullValue;

import io.quarkus.test.junit.QuarkusTest;
import io.restassured.http.ContentType;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

@QuarkusTest
class AdminApiTest {

    private static String login(String login, String password) {
        return given().contentType(ContentType.JSON)
                .body(Map.of("login", login, "password", password))
                .post("/api/auth/login")
                .then().statusCode(200)
                .extract().cookie("SESSION");
    }

    private static String unique(String prefix) {
        return prefix + UUID.randomUUID().toString().substring(0, 8);
    }

    /** Creates a role holding the given permission paths and an active user with it; returns the username. */
    private static String userWithPaths(String admin, String... paths) {
        var permissions = given().cookie("SESSION", admin).queryParam("size", 1000)
                .get("/api/permissions").then().statusCode(200)
                .extract().jsonPath().getList("rows", Map.class);
        var ids = permissions.stream().filter(p -> Arrays.asList(paths).contains(p.get("path"))).map(p -> p.get("id")).toList();
        String roleId = given().cookie("SESSION", admin).contentType(ContentType.JSON)
                .body(Map.of("name", unique("role-"), "permissionIds", ids))
                .post("/api/roles").then().statusCode(200).extract().path("id");
        var username = unique("user-");
        given().cookie("SESSION", admin).contentType(ContentType.JSON)
                .body(Map.of("username", username, "name", "Test User", "password", "secret123", "roleIds", List.of(roleId)))
                .post("/api/users").then().statusCode(200);
        return username;
    }

    @Test
    void rejectsWrongPasswordWithMessage() {
        given().contentType(ContentType.JSON)
                .body(Map.of("login", "admin", "password", "wrong"))
                .post("/api/auth/login")
                .then().statusCode(401).body("message", equalTo("Invalid username or password."));
    }

    @Test
    void requiresSessionForApi() {
        given().get("/api/users").then().statusCode(401);
        given().cookie("SESSION", "not-a-session").get("/api/users").then().statusCode(401);
    }

    @Test
    void returnsMenuOfSignedInUser() {
        given().cookie("SESSION", login("admin", "admin"))
                .get("/api/auth/me")
                .then().statusCode(200)
                .body("username", equalTo("admin"))
                .body("menu.path", hasItem("/users"))
                .body("menu.find { it.name == 'Users' }.parentId", notNullValue());
    }

    @Test
    void savesUserWithRolesAndGroupsAndPagesThem() {
        var admin = login("admin", "admin");
        String groupId = given().cookie("SESSION", admin).contentType(ContentType.JSON)
                .body(Map.of("name", unique("group-"), "description", "Ops"))
                .post("/api/groups").then().statusCode(200)
                .body("createdBy", equalTo("admin")).body("parentGroupId", nullValue())
                .extract().path("id");
        String roleId = given().cookie("SESSION", admin).contentType(ContentType.JSON)
                .body(Map.of("name", unique("role-")))
                .post("/api/roles").then().statusCode(200).extract().path("id");
        var username = unique("jane");

        String userId = given().cookie("SESSION", admin).contentType(ContentType.JSON)
                .body(Map.of("username", username, "name", "Jane", "email", username + "@example.com",
                        "password", "secret123", "roleIds", List.of(roleId), "groupIds", List.of(groupId)))
                .post("/api/users").then().statusCode(200)
                .body("roles.id", containsInAnyOrder(roleId))
                .body("groups.id", containsInAnyOrder(groupId))
                .body("status", equalTo("ACTIVE"))
                .body("passwordHash", nullValue())
                .extract().path("id");

        // Update keeps the password when none is sent
        given().cookie("SESSION", admin).contentType(ContentType.JSON)
                .body(Map.of("id", userId, "username", username, "name", "Jane Doe", "roleIds", List.of(roleId)))
                .post("/api/users").then().statusCode(200).body("name", equalTo("Jane Doe")).body("groups", hasSize(0));
        login(username, "secret123");

        given().cookie("SESSION", admin).queryParam("username", username).queryParam("sort", "-name")
                .get("/api/users").then().statusCode(200)
                .body("total", equalTo(1))
                .body("nextCursor", nullValue())
                .body("rows[0].roles[0].id", equalTo(roleId));
    }

    @Test
    void rejectsDuplicateUsername() {
        var admin = login("admin", "admin");
        given().cookie("SESSION", admin).contentType(ContentType.JSON)
                .body(Map.of("username", "admin", "name", "Copy", "password", "secret123"))
                .post("/api/users").then().statusCode(409).body("message", equalTo("Username admin is already taken."));
    }

    @Test
    void forbidsPagesOutsideGrantedPermissions() {
        var admin = login("admin", "admin");
        var session = login(userWithPaths(admin, "/groups"), "secret123");
        given().cookie("SESSION", session).get("/api/groups").then().statusCode(200);
        given().cookie("SESSION", session).get("/api/users").then().statusCode(403);
        given().cookie("SESSION", session).get("/api/auth/me").then().statusCode(200)
                .body("menu.name", containsInAnyOrder("Administration", "Groups"));
    }

    @Test
    void deletingSessionSignsUserOut() {
        var admin = login("admin", "admin");
        var username = userWithPaths(admin, "/groups");
        var session = login(username, "secret123");
        given().cookie("SESSION", session).get("/api/groups").then().statusCode(200);

        String sessionId = given().cookie("SESSION", admin).queryParam("username", username)
                .get("/api/sessions").then().statusCode(200).body("total", equalTo(1))
                .body("rows[0].username", equalTo(username))
                .body("rows[0].tokenHash", nullValue())
                .extract().path("rows[0].id");
        given().cookie("SESSION", admin).delete("/api/sessions/" + sessionId).then().statusCode(204);

        given().cookie("SESSION", session).get("/api/groups").then().statusCode(401);
    }

    @Test
    void deactivatingUserEndsTheirSessions() {
        var admin = login("admin", "admin");
        var username = userWithPaths(admin, "/groups");
        var session = login(username, "secret123");
        Map<String, Object> user = given().cookie("SESSION", admin).queryParam("username", username)
                .get("/api/users").then().extract().path("rows[0]");

        given().cookie("SESSION", admin).contentType(ContentType.JSON)
                .body(Map.of("id", user.get("id"), "username", username, "name", "Test User", "status", "INACTIVE"))
                .post("/api/users").then().statusCode(200);

        given().cookie("SESSION", session).get("/api/groups").then().statusCode(401);
        given().contentType(ContentType.JSON).body(Map.of("login", username, "password", "secret123"))
                .post("/api/auth/login").then().statusCode(401);
    }

    @Test
    void logoutEndsSession() {
        var session = login("admin", "admin");
        given().cookie("SESSION", session).post("/api/auth/logout").then().statusCode(204);
        given().cookie("SESSION", session).get("/api/auth/me").then().statusCode(401);
    }

    @Test
    void keepsPermissionTreeAcyclic() {
        var admin = login("admin", "admin");
        String parentId = given().cookie("SESSION", admin).contentType(ContentType.JSON)
                .body(Map.of("name", "Reports", "position", 20))
                .post("/api/permissions").then().statusCode(200).extract().path("id");
        String childId = given().cookie("SESSION", admin).contentType(ContentType.JSON)
                .body(Map.of("name", "Sales", "parentId", parentId, "path", "/" + unique("sales-")))
                .post("/api/permissions").then().statusCode(200)
                .body("parentId", equalTo(parentId)).extract().path("id");

        given().cookie("SESSION", admin).contentType(ContentType.JSON)
                .body(Map.of("id", parentId, "name", "Reports", "parentId", childId))
                .post("/api/permissions").then().statusCode(400);
        given().cookie("SESSION", admin).delete("/api/permissions/" + parentId).then().statusCode(409);
        given().cookie("SESSION", admin).delete("/api/permissions/" + childId).then().statusCode(204);
        given().cookie("SESSION", admin).delete("/api/permissions/" + parentId).then().statusCode(204);
    }

    @Test
    void deletesRoleStillAssignedToUser() {
        var admin = login("admin", "admin");
        var username = userWithPaths(admin, "/groups");
        Map<String, Object> user = given().cookie("SESSION", admin).queryParam("username", username)
                .get("/api/users").then().extract().path("rows[0]");
        @SuppressWarnings("unchecked")
        var roleId = ((List<Map<String, Object>>) user.get("roles")).getFirst().get("id");

        given().cookie("SESSION", admin).delete("/api/roles/" + roleId).then().statusCode(204);
        given().cookie("SESSION", admin).get("/api/users/" + user.get("id")).then().statusCode(200).body("roles", hasSize(0));
    }

    @Test
    void rejectsUnknownSortField() {
        given().cookie("SESSION", login("admin", "admin")).queryParam("sort", "passwordHash")
                .get("/api/users").then().statusCode(400);
    }
}
