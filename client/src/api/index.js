import {isEmpty} from "../utils/Utils";
import I18n from "../locale/I18n";
import {useAppStore} from "../stores/AppStore";
import {paginationQueryParams} from "../utils/Pagination";

//Internal API
function validateResponse(showErrorDialog) {
    return res => {
        if (!res.ok) {
            if (res.type === "opaqueredirect") {
                setTimeout(() => window.location.reload(true), 100);
                return res;
            }
            const error = new Error(res.statusText);
            error.response = res;
            if (showErrorDialog && res.status === 401) {
                window.location.reload(true);
                return;
            }
            if (showErrorDialog) {
                setTimeout(() => {
                    throw error;
                }, 250);
            }
            throw error;
        }
        const sessionAlive = res.headers.get("x-session-alive");
        if (sessionAlive !== "true") {
            window.location.reload(true);
        }
        return res;

    };
}

// It is not allowed to put non ASCI characters in HTTP headers
function sanitizeHeader(s) {
    if (typeof s === 'string' || s instanceof String) {
        s = s.replace(/[^\x00-\x7F]/g, ""); // eslint-disable-line no-control-regex
    }
    return isEmpty(s) ? "NON_ASCII_ONLY" : s;
}

function validFetch(path, options, headers = {}, showErrorDialog = true) {

    const contentHeaders = {
        "Accept": "application/json",
        "Content-Type": "application/json",
        "Accept-Language": I18n.locale,
        "X-CSRF-TOKEN": useAppStore.getState().csrfToken,
        ...headers
    };
    const impersonator = useAppStore.getState().impersonator;
    if (impersonator) {
        contentHeaders["X-IMPERSONATE-ID"] = sanitizeHeader(useAppStore.getState().user.id);
    }
    const fetchOptions = Object.assign({}, {headers: contentHeaders}, options, {
        credentials: "same-origin",
        redirect: "manual",
        changeOrigin: false,
    });
    return fetch(path, fetchOptions).then(validateResponse(showErrorDialog))

}

function fetchJson(path, options = {}, headers = {}, showErrorDialog = true) {
    return validFetch(path, options, headers, showErrorDialog)
        .then(res => res.json());
}

function postPutJson(path, body, method, showErrorDialog = true) {
    const jsonBody = JSON.stringify(body);
    return fetchJson(path, {method: method, body: jsonBody}, {}, showErrorDialog);
}

function fetchDelete(path, showErrorDialog = true) {
    return validFetch(path, {method: "delete"}, {}, showErrorDialog);
}

//Base
export function health() {
    return fetchJson("/internal/health");
}

export function configuration() {
    return fetchJson("/roles/api/v1/users/config", {}, {}, false);
}

//Users
//The menu model is owned by SURF Access, the Invite server fetches it for the current user
export function menu(organizationId) {
    const query = organizationId ? `?organizationId=${encodeURIComponent(organizationId)}` : "";
    return fetchJson(`/roles/api/v1/users/menu${query}`, {}, {}, false);
}

//The organizations (identity providers) of the roles the user manages, suggested when activating SURF Access
export function accessOrganizations() {
    return fetchJson("/roles/api/v1/users/access-organizations", {}, {}, false);
}

export function me() {
    return fetchJson("/roles/api/v1/users/me", {}, {}, false);
}

export function other(id) {
    return fetchJson(`/roles/api/v1/users/other/${id}`, {}, {}, false);
}

export function institutionAdminsbyRole(roleId) {
    return fetchJson(`/roles/api/v1/users/institution-admins/${roleId}`, {}, {}, false);
}

export function applicationManagers() {
    return fetchJson("/roles/api/v1/users/applicationManagers", {}, {}, false);
}

export function institutionAdmins(includeMe=false) {
    const queryPart = includeMe ? "?includeMe=true" : ""
    return fetchJson(`/roles/api/v1/users/institutionAdmins${queryPart}`, {}, {}, false);
}

export function removeInstitutionAdmin(user) {
    return postPutJson(`/roles/api/v1/users/removeInstitutionAdmin/${user.id}`, {}, "PUT", false);
}

export function removeApplicationManager(user) {
    return postPutJson(`/roles/api/v1/users/removeApplicationManager/${user.id}`, {}, "PUT", false);
}

export function searchUsers(pagination = {}) {
    const queryPart = paginationQueryParams(pagination, {})
    return fetchJson(`/roles/api/v1/users/search?${queryPart}`);
}

export function searchUsersByApplication(pagination = {}) {
    const queryPart = paginationQueryParams(pagination, {})
    return fetchJson(`/roles/api/v1/users/search-by-application?${queryPart}`);
}

export function csrf() {
    return fetchJson("/roles/api/v1/csrf", {}, {}, false);
}

export function logout() {
    return fetchJson("/roles/api/v1/users/logout");
}

export function sendFeedback(formData) {
    return postPutJson("/roles/api/v1/feedback", formData, "POST");
}

export function reportError(error) {
    return postPutJson("/roles/api/v1/users/error", error, "post");
}

export function deleteUser(userId) {
    return fetchDelete(`/roles/api/v1/users/${userId}`);
}
//Invitations
export function invitationByHash(hash) {
    return fetchJson(`/roles/api/v1/invitations/public?hash=${hash}`, {}, {}, false);
}

export function newInvitation(invitationRequest) {
    return postPutJson("/roles/api/v1/invitations", invitationRequest, "POST");
}

export function acceptInvitation(hash, invitationId) {
    const body = {hash: hash, invitationId: invitationId};
    return postPutJson("/roles/api/v1/invitations/accept", body, "POST", false);
}

export function invitationsByRoleId(roleId) {
    return fetchJson(`/roles/api/v1/invitations/roles/${roleId}`, {}, {}, false);
}

export function invitationsMine() {
    return fetchJson("/roles/api/v1/invitations/mine", {}, {}, false);
}

export function resendInvitation(invitationId) {
    return postPutJson(`/roles/api/v1/invitations/${invitationId}`, {}, "PUT");
}

export function deleteInvitation(invitationId) {
    return fetchDelete(`/roles/api/v1/invitations/${invitationId}`);
}

export function allInvitations() {
    return fetchJson(`/roles/api/v1/invitations/all`, {}, {}, false);
}

export function searchInvitations(roleId, pagination = {}) {
    if (roleId) {
        pagination.roleId = roleId;
    }
    const queryPart = paginationQueryParams(pagination, {})
    return fetchJson(`/roles/api/v1/invitations/search?${queryPart}`, {}, {}, false);
}

//Manage
export function allProviders() {
    return fetchJson("/roles/api/v1/manage/providers");
}

export function eduidIdentityProvider() {
    return fetchJson("/roles/api/v1/manage/eduid-identity-provider");
}

export function requestedAuthnContextValues() {
    return fetchJson("/roles/api/v1/manage/requested-authn-context-values");
}

export function applicationsFromManage() {
    return fetchJson("/roles/api/v1/manage/applications")
}

export function allApplicationsFromManage() {
    return fetchJson("/roles/api/v1/manage/all-applications")
}

export function hasProvisionings(manageId) {
    return fetchJson(`/roles/api/v1/manage/provisionings/${manageId}`);
}

export function allIdentityProviders() {
    return fetchJson("/roles/api/v1/manage/identity-providers");
}

export function applicationsForInstitutionAdmin() {
    return fetchJson("/roles/api/v1/manage/application-institution-admin");
}


//Roles
export function rolesByApplication(force = true, pagination = {}) {
    const queryPart = paginationQueryParams(pagination, {force: !!force});
    return fetchJson(`/roles/api/v1/roles?${queryPart}`);
}

export function roleOptions() {
    return fetchJson("/api/v1/roles/options");
}

export function rolesPerApplicationManageId(manageId) {
    return fetchJson(`/roles/api/v1/roles/application/${manageId}`);
}

export function roleByID(roleID, showErrorDialog = true) {
    return fetchJson(`/roles/api/v1/roles/${roleID}`, {}, {}, showErrorDialog);
}

export function createRole(role) {
    return postPutJson("/roles/api/v1/roles", role, "POST", false);
}

export function updateRole(role) {
    return postPutJson("/roles/api/v1/roles", role, "PUT", false);
}

export function deleteRole(role) {
    return fetchDelete(`/roles/api/v1/roles/${role.id}`, false);
}

//User roles
export function managersByRoleId(roleId) {
    return fetchJson(`/roles/api/v1/user_roles/managers/${roleId}`, {}, {}, false);
}

export function searchUserRolesByRoleId(roleId, isGuests, pagination = {}) {
    const queryPart = paginationQueryParams(pagination, {})
    return fetchJson(`/roles/api/v1/user_roles/search/${roleId}/${isGuests}?${queryPart}`, {}, {}, false);
}

export function updateUserRoleEndData(userRoleId, endDate) {
    return postPutJson("/roles/api/v1/user_roles", {userRoleId, endDate}, "PUT");
}

export function consequencesRoleDeletion(roleId) {
    return fetchJson(`/roles/api/v1/user_roles/consequences/${roleId}`, {}, {}, true);
}

export function deleteUserRole(userRoleId, isGuest) {
    return fetchDelete(`/roles/api/v1/user_roles/${userRoleId}/${isGuest}`, false);
}

//API tokens
export function apiTokens() {
    return fetchJson("/roles/api/v1/tokens");
}

export function generateToken() {
    return fetchJson("/roles/api/v1/tokens/generate-token");
}

export function createToken(description, organizationGUID) {
    const body = {description: description, organizationGUID: organizationGUID};
    return postPutJson("/roles/api/v1/tokens", body, "POST");
}

export function deleteToken(token) {
    return fetchDelete(`/roles/api/v1/tokens/${token.id}`);
}


//Validations
export function validate(type, value) {
    return isEmpty(value) ? Promise.resolve({valid: true}) :
        postPutJson("/roles/api/v1/validations/validate", {type, value}, "POST");
}

//System
export function cronCleanup() {
    return fetchJson("/roles/api/v1/system/cron/cleanup")
}

export function cronExpiryNotifications() {
    return fetchJson("/roles/api/v1/system/cron/expiry-notifications")
}

export function expiryUserRoles() {
    return fetchJson("/roles/api/v1/system/expiry-user-roles")
}

export function performanceSeed() {
    return postPutJson("/roles/api/v1/system/performance-seed", {}, "PUT")
}

export function rolesUnknownInManage() {
    return fetchJson("/roles/api/v1/system/unknown-roles")
}
//Audit
export function searchUserRoleAudits(pagination = {}, roleId = null) {
    const queryPart = paginationQueryParams(pagination, {roleId: roleId});
    return fetchJson(`/roles/api/v1/user_roles_audit/search?${queryPart}`);
}

export function fetchRoles() {
    return fetchJson("/roles/api/v1/user_roles_audit/roles");
}
