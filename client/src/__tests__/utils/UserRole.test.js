import { describe, it, expect } from 'vitest';
import {
    activeUserRoles,
    allowedAuthoritiesForInvitation,
    allowedToDeleteInvitation,
    allowedToEditRole,
    allowedToRenewUserRole,
    AUTHORITIES,
    highestAuthority,
    isUserAllowed,
    isUserRoleExpired,
    markAndFilterRoles
} from "../../utils/UserRole";
import {authorityForRole} from "../../utils/Authority";

const applicationUsagesForManageId = manageId => {
    return [{application: {manageId: manageId}}];
}

describe('UserRole', () => {
    it("Test isUserAllowed", () => {
        let user = {userRoles: [{authority: AUTHORITIES.GUEST}]}
        expect(isUserAllowed(AUTHORITIES.INVITER, user)).toBeFalsy();

        user = {superUser: true}
        expect(isUserAllowed(AUTHORITIES.SUPER_USER, user)).toBeTruthy();

        user = {userRoles: [{authority: AUTHORITIES.GUEST}, {authority: AUTHORITIES.MANAGER}]}
        expect(isUserAllowed(AUTHORITIES.SUPER_USER, user)).toBeFalsy();
        expect(isUserAllowed(AUTHORITIES.MANAGER, user)).toBeTruthy();

        expect(() => isUserAllowed("nope", user)).toThrow(Error);
    });

    it("Allowed authorities for invitation - superUser", () => {
        const user = {superUser: true}

        const authorities = allowedAuthoritiesForInvitation(user, []);
        let expected = [AUTHORITIES.SUPER_USER, AUTHORITIES.INSTITUTION_ADMIN, AUTHORITIES.APPLICATION_MANAGER, AUTHORITIES.MANAGER, AUTHORITIES.INVITER, AUTHORITIES.GUEST];
        expect(authorities).toEqual(expected);
    });

    it("Allowed authorities for invitation - manager", () => {
        const researchUserRole = {authority: AUTHORITIES.MANAGER, role: {id: "1", manageId: "2"}};
        const mailUserRole = {authority: AUTHORITIES.INVITER, role: {id: "3", manageId: "9"}};
        const user = {userRoles: [researchUserRole, mailUserRole]}

        let authorities = allowedAuthoritiesForInvitation(user, []);
        expect(authorities).toEqual([AUTHORITIES.INVITER, AUTHORITIES.GUEST]);

        authorities = allowedAuthoritiesForInvitation(user, [mailUserRole.role]);
        expect(authorities).toEqual([AUTHORITIES.GUEST]);

    });

    it("Allowed to renew UserRole", () => {
        const research = {
            authority: AUTHORITIES.MANAGER,
            role: {id: "1", applicationUsages: applicationUsagesForManageId("2")}
        };
        const mail = {
            authority: AUTHORITIES.INVITER,
            role: {id: "3", applicationUsages: applicationUsagesForManageId("9")}
        };
        const calendar = {
            authority: AUTHORITIES.GUEST,
            role: {id: "3", applicationUsages: applicationUsagesForManageId("9")}
        };
        let user = {superUser: true}
        expect(allowedToRenewUserRole(user, null)).toBeTruthy();

        user = {userRoles: [calendar]}
        expect(allowedToRenewUserRole(user, calendar)).toBeFalsy();

        user = {userRoles: [research]}
        expect(allowedToRenewUserRole(user, {authority: AUTHORITIES.SUPER_USER})).toBeFalsy();
        expect(allowedToRenewUserRole(user, {authority: AUTHORITIES.MANAGER})).toBeFalsy();
        expect(allowedToRenewUserRole(user, {
            authority: AUTHORITIES.INVITER,
            role: {id: "9", applicationUsages: applicationUsagesForManageId("9")}
        })).toBeFalsy();
        expect(allowedToRenewUserRole(user, {
            authority: AUTHORITIES.INVITER,
            role: {id: "1", applicationUsages: applicationUsagesForManageId("9")}
        })).toBeTruthy();
        expect(allowedToRenewUserRole(user, {
            authority: AUTHORITIES.INVITER,
            role: {id: "9", applicationUsages: applicationUsagesForManageId("2")}
        })).toBeTruthy();

        user = {userRoles: [mail]}
        expect(allowedToRenewUserRole(user, {
            authority: AUTHORITIES.INVITER,
            role: {id: "3", applicationUsages: applicationUsagesForManageId("9")}
        })).toBeFalsy();
        expect(allowedToRenewUserRole(user, {
            authority: AUTHORITIES.GUEST,
            role: {id: "1", applicationUsages: applicationUsagesForManageId("11")}
        })).toBeFalsy();
        expect(allowedToRenewUserRole(user, {
            authority: AUTHORITIES.GUEST,
            role: {id: "3", applicationUsages: applicationUsagesForManageId("11")}
        })).toBeTruthy();

        // An institution admin is allowed to CRUD for every role that is owned by the organization of the insitution admin
        user = {institutionAdmin: true, applications: [{id: "2"}]}
        expect(allowedToRenewUserRole(user, research)).toBeTruthy();
        expect(allowedToRenewUserRole(user, mail)).toBeFalsy();

    })

    it("Allowed to renew guestIncluded UserRole as Inviter", () => {
        const calendar = {
            authority: AUTHORITIES.INVITER,
            role: {id: "1", applicationUsages: applicationUsagesForManageId("1")}
        };
        const user = {userRoles: [calendar]}
        expect(allowedToRenewUserRole(user, {
            authority: AUTHORITIES.MANAGER,
            role: {id: "1", applicationUsages: applicationUsagesForManageId("1")}
        })).toBeFalsy();

        expect(allowedToRenewUserRole(user, {
            authority: AUTHORITIES.MANAGER,
            role: {id: "1", applicationUsages: applicationUsagesForManageId("1")}
        }, true, true)).toBeTruthy();
    })

    it("Allowed to renew UserRole of a different role with the same application, only as manager or higher", () => {
        const calendarManager = {
            authority: AUTHORITIES.MANAGER,
            role: {id: "1", applicationUsages: applicationUsagesForManageId("1")}
        };
        const userWithWikiAuthority = authority => ({
            userRoles: [calendarManager, {
                authority: authority,
                role: {id: "2", applicationUsages: applicationUsagesForManageId("2")}
            }]
        });
        //Not a role of the user, but it has the same application as the wiki role
        const target = authority => ({
            authority: authority,
            role: {id: "3", applicationUsages: applicationUsagesForManageId("2")}
        });
        [AUTHORITIES.GUEST, AUTHORITIES.INVITER].forEach(authority => {
            const user = userWithWikiAuthority(authority);
            expect(allowedToRenewUserRole(user, target(AUTHORITIES.INVITER))).toBeFalsy();
            expect(allowedToRenewUserRole(user, target(AUTHORITIES.GUEST))).toBeFalsy();
        });
        [AUTHORITIES.MANAGER, AUTHORITIES.INSTITUTION_ADMIN].forEach(authority => {
            const user = userWithWikiAuthority(authority);
            expect(allowedToRenewUserRole(user, target(AUTHORITIES.INVITER))).toBeTruthy();
            expect(allowedToRenewUserRole(user, target(AUTHORITIES.GUEST))).toBeTruthy();
            expect(allowedToRenewUserRole(user, target(AUTHORITIES.MANAGER))).toBeFalsy();
        });
    });

    it("Allowed to renew UserRole of the same role, only with a higher authority in that role", () => {
        const calendarManager = {
            authority: AUTHORITIES.MANAGER,
            role: {id: "1", applicationUsages: applicationUsagesForManageId("1")}
        };
        const wiki = {id: "2", applicationUsages: applicationUsagesForManageId("2")};
        const userWithWikiAuthority = authority => ({
            id: 1,
            userRoles: [calendarManager, {authority: authority, role: wiki}]
        });
        const target = authority => ({authority: authority, role: wiki, user_id: 2});

        const guest = userWithWikiAuthority(AUTHORITIES.GUEST);
        expect(allowedToRenewUserRole(guest, target(AUTHORITIES.INVITER))).toBeFalsy();
        expect(allowedToRenewUserRole(guest, target(AUTHORITIES.GUEST))).toBeFalsy();
        //The guest part of a manager
        expect(allowedToRenewUserRole(guest, target(AUTHORITIES.MANAGER), true, true)).toBeFalsy();
        expect(allowedToDeleteInvitation(guest, {
            intended_authority: AUTHORITIES.GUEST,
            user_id: 2,
            roles: [{role: wiki}]
        })).toBeFalsy();

        const inviter = userWithWikiAuthority(AUTHORITIES.INVITER);
        expect(allowedToRenewUserRole(inviter, target(AUTHORITIES.INVITER))).toBeFalsy();
        expect(allowedToRenewUserRole(inviter, target(AUTHORITIES.GUEST))).toBeTruthy();
        expect(allowedToRenewUserRole(inviter, target(AUTHORITIES.MANAGER), true, true)).toBeTruthy();

        const manager = userWithWikiAuthority(AUTHORITIES.MANAGER);
        expect(allowedToRenewUserRole(manager, target(AUTHORITIES.MANAGER))).toBeFalsy();
        expect(allowedToRenewUserRole(manager, target(AUTHORITIES.INVITER))).toBeTruthy();
        expect(allowedToRenewUserRole(manager, target(AUTHORITIES.GUEST))).toBeTruthy();
    });

    it("Allowed to delete Invitation", () => {
        const mail = {
            authority: AUTHORITIES.INVITER,
            role: {id: "1", applicationUsages: applicationUsagesForManageId("10")}
        };
        const research = {
            authority: AUTHORITIES.INVITER,
            role: {id: "2", applicationUsages: applicationUsagesForManageId("11")}
        };
        const user = {userRoles: [mail, research]}
        const invitation = {intended_authority: AUTHORITIES.GUEST, roles: [mail, research]};
        expect(allowedToDeleteInvitation(user, invitation)).toBeTruthy();

        invitation.intended_authority = AUTHORITIES.INVITER;
        expect(allowedToDeleteInvitation(user, invitation)).toBeFalsy();
    });

    it("Allowed to edit", () => {
        const role = {id: 1, applicationUsages: applicationUsagesForManageId("1")};
        const user = {
            institutionAdmin: true,
            applications: [{id: "1"}],
            userRoles: [{authority: AUTHORITIES.INVITER, role: role}]
        }
        expect(allowedToEditRole(user, role)).toBeTruthy();
    });

    it("Highest authority", () => {
        const user = {
            institutionAdmin: true,
        }
        expect(highestAuthority(user, false)).toEqual(AUTHORITIES.INSTITUTION_ADMIN);
    });

    describe("Expired userRoles of the user", () => {
        const nowInSeconds = Math.floor(Date.now() / 1000);
        const past = nowInSeconds - 60;
        const future = nowInSeconds + 60 * 60;
        const wiki = {id: 1, name: "Wiki", applicationUsages: applicationUsagesForManageId("1"), applicationMaps: []};
        const mail = {id: 2, name: "Mail", applicationUsages: applicationUsagesForManageId("1"), applicationMaps: []};
        const userWithRole = (authority, endDate) => ({id: 9, userRoles: [{authority, endDate, role: {...wiki}}]});
        const target = (authority, role = wiki, endDate = null) => ({authority, role, endDate, user_id: 10});

        it("isUserRoleExpired", () => {
            expect(isUserRoleExpired({endDate: past})).toBe(true);
            expect(isUserRoleExpired({endDate: future})).toBe(false);
            expect(isUserRoleExpired({endDate: null})).toBe(false);
            expect(isUserRoleExpired({})).toBe(false);
        });

        it("activeUserRoles", () => {
            const userRoles = [{id: 1, endDate: past}, {id: 2, endDate: future}, {id: 3, endDate: null}];
            expect(activeUserRoles({userRoles}).map(userRole => userRole.id)).toEqual([2, 3]);
            expect(activeUserRoles({})).toEqual([]);
        });

        it.each([["future", future], ["null", null]])("Rights are kept with a %s endDate", (_, endDate) => {
            const manager = userWithRole(AUTHORITIES.MANAGER, endDate);
            expect(highestAuthority(manager)).toEqual(AUTHORITIES.MANAGER);
            expect(isUserAllowed(AUTHORITIES.MANAGER, manager)).toBe(true);
            expect(allowedToEditRole(manager, wiki)).toBe(true);
            expect(allowedToRenewUserRole(manager, target(AUTHORITIES.INVITER))).toBe(true);
            //Not the same role, but the same application
            expect(allowedToRenewUserRole(manager, target(AUTHORITIES.INVITER, mail))).toBe(true);
            expect(allowedAuthoritiesForInvitation(manager, [])).toEqual([AUTHORITIES.INVITER, AUTHORITIES.GUEST]);
            expect(authorityForRole(manager, wiki)).toEqual(AUTHORITIES.MANAGER);
            expect(markAndFilterRoles(manager, [], "en", "multiple", "and", "name", false)).toHaveLength(1);

            const inviter = userWithRole(AUTHORITIES.INVITER, endDate);
            expect(highestAuthority(inviter)).toEqual(AUTHORITIES.INVITER);
            expect(allowedToRenewUserRole(inviter, target(AUTHORITIES.GUEST))).toBe(true);
        });

        it.each([AUTHORITIES.MANAGER, AUTHORITIES.INVITER])("An expired %s has the rights of a user without roles", authority => {
            [userWithRole(authority, past), {id: 9, userRoles: []}].forEach(user => {
                expect(highestAuthority(user)).toEqual(AUTHORITIES.GUEST);
                expect(isUserAllowed(AUTHORITIES.INVITER, user)).toBe(false);
                expect(allowedToEditRole(user, wiki)).toBe(false);
                expect(allowedToRenewUserRole(user, target(AUTHORITIES.INVITER))).toBeFalsy();
                expect(allowedToRenewUserRole(user, target(AUTHORITIES.GUEST))).toBeFalsy();
                expect(allowedToDeleteInvitation(user, {
                    intended_authority: AUTHORITIES.GUEST,
                    user_id: 10,
                    roles: [{role: wiki}]
                })).toBe(false);
                expect(allowedAuthoritiesForInvitation(user, [wiki])).toEqual([]);
                expect(authorityForRole(user, wiki)).toBeNull();
                expect(markAndFilterRoles(user, [], "en", "multiple", "and", "name", false)).toEqual([]);
            });
        });

        it("An expired role gives no rights next to an active role", () => {
            const calendar = {id: 3, name: "Calendar", applicationUsages: applicationUsagesForManageId("3")};
            const user = {
                id: 9,
                userRoles: [
                    {authority: AUTHORITIES.MANAGER, endDate: past, role: wiki},
                    {authority: AUTHORITIES.MANAGER, endDate: null, role: calendar}
                ]
            };
            expect(allowedToEditRole(user, calendar)).toBe(true);
            expect(allowedToEditRole(user, wiki)).toBe(false);
            expect(allowedToRenewUserRole(user, target(AUTHORITIES.GUEST, calendar))).toBe(true);
            expect(allowedToRenewUserRole(user, target(AUTHORITIES.GUEST, wiki))).toBeFalsy();
            //No rights through the application of the expired role
            expect(allowedToRenewUserRole(user, target(AUTHORITIES.GUEST, mail))).toBeFalsy();
        });

        it("An active manager may renew the expired role of another user", () => {
            const manager = userWithRole(AUTHORITIES.MANAGER, null);
            expect(allowedToRenewUserRole(manager, target(AUTHORITIES.INVITER, wiki, past))).toBe(true);
            expect(allowedToRenewUserRole(manager, target(AUTHORITIES.GUEST, wiki, past))).toBe(true);
        });
    });
});
