import {isEmpty} from "./Utils";
import {deriveApplicationAttributes} from "./Manage";
import {sortObjects} from "./Sort";

export const INVITATION_STATUS = {
    OPEN: "OPEN",
    ACCEPTED: "ACCEPTED",
    EXPIRED: "EXPIRED"
}


export const AUTHORITIES = {
    SUPER_USER: "SUPER_USER",
    INSTITUTION_ADMIN: "INSTITUTION_ADMIN",
    APPLICATION_MANAGER: "APPLICATION_MANAGER",
    MANAGER: "MANAGER",
    INVITER: "INVITER",
    GUEST: "GUEST"
}

const AUTHORITIES_HIERARCHY = {
    [AUTHORITIES.SUPER_USER]: 1,
    [AUTHORITIES.INSTITUTION_ADMIN]: 2,
    [AUTHORITIES.APPLICATION_MANAGER]: 3,
    [AUTHORITIES.MANAGER]: 4,
    [AUTHORITIES.INVITER]: 5,
    [AUTHORITIES.GUEST]: 6
}

//An expired userRole has an endDate (epoch seconds) in the past, without an endDate a userRole never expires
export const isUserRoleExpired = userRole => !isEmpty(userRole.endDate) && userRole.endDate * 1000 < Date.now();

//Expired userRoles are still returned by the server, but the user can't derive any rights from them
export const activeUserRoles = user => (user.userRoles || []).filter(userRole => !isUserRoleExpired(userRole));

export const highestAuthority = (user, forceApplications = true) => {
    if (user.superUser) {
        return AUTHORITIES.SUPER_USER;
    }
    if (user.institutionAdmin && (!isEmpty(user.applications) || !forceApplications)) {
        return AUTHORITIES.INSTITUTION_ADMIN;
    }
    if (!isEmpty(user.userApplications)) {
        return AUTHORITIES.APPLICATION_MANAGER;
    }
    return activeUserRoles(user).reduce((acc, u) => {
        if (AUTHORITIES_HIERARCHY[acc] > AUTHORITIES_HIERARCHY[AUTHORITIES[u.authority]]) {
            return u.authority
        }
        return acc;
    }, AUTHORITIES.GUEST);
}

export const isUserAllowed = (minimalAuthority, user) => {
    if (user.superUser) {
        return true;
    }
    if (!Object.keys(AUTHORITIES).includes(minimalAuthority)) {
        throw new Error(`${minimalAuthority} is not a valid authority`);
    }
    const authority = highestAuthority(user);
    return AUTHORITIES_HIERARCHY[authority] <= AUTHORITIES_HIERARCHY[minimalAuthority];
}

const roleIsConnectedToApp = (role, app) => {
    return role.applicationUsages
        .map(appUsage => appUsage.application.manageId)
        .includes(app.id)
}

const isManagerForUserRole = (user, userRole) => {
    if (AUTHORITIES_HIERARCHY[userRole.authority] <= AUTHORITIES_HIERARCHY[AUTHORITIES.MANAGER]) {
        return false;
    }
    const userRoleManageIdentifiers = userRole.role.applicationUsages.map(appUsage => appUsage.application.manageId);
    return activeUserRoles(user)
        .filter(ur => AUTHORITIES_HIERARCHY[ur.authority] <= AUTHORITIES_HIERARCHY[AUTHORITIES.MANAGER])
        .some(ur => ur.role.applicationUsages.some(appUsage => userRoleManageIdentifiers.includes(appUsage.application.manageId)))
}

//Same rule as on the server, being a member of the role is not enough
const hasHigherAuthorityInRole = (user, role, authority) => activeUserRoles(user)
    .some(ur => ur.role.id === role.id && AUTHORITIES_HIERARCHY[ur.authority] < AUTHORITIES_HIERARCHY[authority]);

export const allowedToEditRole = (user, role) => {
    if (user.superUser) {
        return true;
    }
    if (!isUserAllowed(AUTHORITIES.MANAGER, user)) {
        return false;
    }
    if (user.institutionAdmin && (user.applications || []).some(app => roleIsConnectedToApp(role, app))) {
        return true;
    }
    if (!isEmpty(user.userApplications)) {
        //All of application usages of the Role must be owned by the user
        const roleApplicationIdentifiers = role.applicationUsages.map(applicationUsage => applicationUsage.application.id);
        const userApplicationIdentifiers = user.userApplications.map(userApplication => userApplication.application.id);
        const isApplicationManager = roleApplicationIdentifiers.every(applicationId => userApplicationIdentifiers.includes(applicationId));
        if (isApplicationManager) {
            return true;
        }
    }
    //One the userRoles must have the same manageId as the role
    const userRole = activeUserRoles(user).find(userRole => userRole.role.id === role.id);
    return !isEmpty(userRole) && AUTHORITIES_HIERARCHY[userRole.authority] <= AUTHORITIES_HIERARCHY[AUTHORITIES.MANAGER];
}

export const allowedToDeleteInvitation = (user, invitation) => {
    return (!isEmpty(invitation.user_id) && invitation.user_id === user.id) ||
        invitation.roles
            .every(invitationRole => allowedToRenewUserRole(user, {
                ...invitationRole,
                authority: invitation.intended_authority,
                user_id: invitation.user_id
            }))
}

export const allowedToRenewUserRole = (user, userRole, deleteAction = false, targetGuestRole = false) => {
    if (user.superUser) {
        return true;
    }
    if (deleteAction && (user.id === userRole.userInfo?.id || user.id === userRole.user_id)) {
        return true;
    }
    const allowedByApplicationForInstitutionAdmin = user.institutionAdmin && (user.applications || [])
        .some(application => roleIsConnectedToApp(userRole.role, application));
    const allowedByApplicationManager = (user.userApplications || [])
        .some(userApp => roleIsConnectedToApp(userRole.role, userApp.applicationMap));
    const allowedByApplicationForManager = isManagerForUserRole(user, userRole);
    const usedAuthority = targetGuestRole ? AUTHORITIES.GUEST : userRole.authority
    switch (usedAuthority) {
        case AUTHORITIES.SUPER_USER:
            return false;
        case AUTHORITIES.INSTITUTION_ADMIN:
            return false;
        case AUTHORITIES.APPLICATION_MANAGER:
            return allowedByApplicationForInstitutionAdmin;
        case AUTHORITIES.MANAGER:
            return allowedByApplicationForInstitutionAdmin || allowedByApplicationManager;
        case AUTHORITIES.INVITER :
            return allowedByApplicationManager || isUserAllowed(AUTHORITIES.MANAGER, user) &&
                (hasHigherAuthorityInRole(user, userRole.role, usedAuthority)
                    || allowedByApplicationForManager
                    || allowedByApplicationForInstitutionAdmin);
        case  AUTHORITIES.GUEST:
            return allowedByApplicationManager || isUserAllowed(AUTHORITIES.INVITER, user) &&
                (hasHigherAuthorityInRole(user, userRole.role, usedAuthority)
                    || allowedByApplicationForManager
                    || allowedByApplicationForInstitutionAdmin);
        default:
            return false
    }
}

export const urnFromRole = (groupUrnPrefix, role) => role.teamsOrigin ? role.urn : `${groupUrnPrefix}:${role.identifier}:${role.shortName}`;

export const markAndFilterRoles = (user, allRoles, locale, multiple, separator, sort, reversed) => {
    allRoles.forEach(role => {
        role.isUserRole = false;
        role.label = role.name;
        role.value = role.id;
        deriveApplicationAttributes(role, locale, multiple, separator);
    });
    if (!user.superUser) {
        const userRoles = activeUserRoles(user)
            .filter(userRole => userRole.authority !== AUTHORITIES.GUEST);
        userRoles.forEach(userRole => {
            userRole.isUserRole = true;
            const role = userRole.role;
            deriveApplicationAttributes(role, locale, multiple, separator);
            userRole.name = role.name;
            userRole.label = role.name;
            userRole.value = role.id;
            userRole.landingPage = role.landingPage;
            userRole.description = role.description;
            userRole.defaultExpiryDays = role.defaultExpiryDays;
            userRole.eduIDOnly = role.eduIDOnly;
            userRole.enforceEmailEquality = role.enforceEmailEquality;
            userRole.overrideSettingsAllowed = role.overrideSettingsAllowed;
            userRole.applicationName = role.applicationName;
            userRole.applicationOrganizationName = role.applicationOrganizationName;
            userRole.applicationMaps = role.applicationMaps;
            userRole.applications = role.applications;
            userRole.logo = role.logo;
            userRole.userRoleCount = role.userRoleCount;
        })
        const filteredRoles = allRoles
            .filter(role => userRoles.every(userRole => userRole.role.id !== role.id))
            .concat(userRoles)
        return sortObjects(filteredRoles, sort, reversed);
    }
    return sortObjects(allRoles, sort, reversed);
}

export const allowedAuthoritiesForInvitation = (user, selectedRoles) => {
    if (user.superUser) {
        //The superuser has no organization guid, but is allowed to add one
        return Object.keys(AUTHORITIES);
    }
    //Return only the AUTHORITIES where the user has the correct authority per selectedRole
    if (user.institutionAdmin && !isEmpty(user.applications)) {
        const nonInstitutionalRoles = selectedRoles.filter(role => user.organizationGUID !== role.organizationGUID);
        if (nonInstitutionalRoles.length === 0) {
            return Object.keys(AUTHORITIES)
                .filter(authority => authority !== AUTHORITIES.SUPER_USER);
        } else {
            //If the user is an institution-admin but is also a regular inviter or manager of another non-institutional role, then filter the authorities
            const allowedAuthority = nonInstitutionalRoles
                .reduce((acc, userRole) => {
                    if (acc === null || AUTHORITIES_HIERARCHY[userRole.authority] > AUTHORITIES_HIERARCHY[acc]) {
                        return userRole.authority;
                    }
                    return acc;
                }, null) || AUTHORITIES.INVITER;
            return Object.keys(AUTHORITIES)
                .filter(auth => AUTHORITIES_HIERARCHY[auth] > AUTHORITIES_HIERARCHY[allowedAuthority]);
        }
    }
    if (!isEmpty(user.userApplications)) {
        //if all the roles are linked to the userApplications of the user ,then everything excluding Application Manager and up is included
        //otherwise fall back to the userRole
        const manageIdentifierRequired = selectedRoles
            .map(role => (role.isUserRole ? role.role : role).applicationUsages || [])
            .flatMap(usages => usages.map(appUsage => appUsage.application.manageId));
        const manageIdentifiers = user.userApplications.map(userApp => userApp.application.manageId);
        const allRolesAllowed = manageIdentifierRequired.every(manageId => manageIdentifiers.includes(manageId));
        if (allRolesAllowed) {
            return Object.keys(AUTHORITIES)
                .filter(auth => AUTHORITIES_HIERARCHY[auth] > AUTHORITIES_HIERARCHY[AUTHORITIES.APPLICATION_MANAGER]);
        }
    }
    if (isEmpty(selectedRoles)) {
        const authority = highestAuthority(user);
        return Object.keys(AUTHORITIES)
            .filter(auth => AUTHORITIES_HIERARCHY[auth] > AUTHORITIES_HIERARCHY[authority]);
    }
    const userRolesForSelectedRoles = selectedRoles
        .filter(role => {
            role = role.isUserRole ? role.role : role;
            return (!isEmpty(user.organizationGUID) && user.organizationGUID === role.organizationGUID) ||
                activeUserRoles(user).some(userRole => userRole.role.id === role.id)
        });

    if (!isUserAllowed(AUTHORITIES.INVITER, user)) {
        return [];
    }

    const leastImportantAuthority = userRolesForSelectedRoles
        .reduce((acc, userRole) => {
            if (acc === null || AUTHORITIES_HIERARCHY[userRole.authority] > AUTHORITIES_HIERARCHY[acc]) {
                return userRole.authority;
            }
            return acc;
        }, null) || AUTHORITIES.INVITER;

    return Object.keys(AUTHORITIES)
        .filter(auth => AUTHORITIES_HIERARCHY[auth] > AUTHORITIES_HIERARCHY[leastImportantAuthority]);

}

