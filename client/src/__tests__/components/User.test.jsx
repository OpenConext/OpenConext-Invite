import {afterEach, beforeEach, describe, expect, it, vi} from "vitest";
import {act} from "react";
import {createRoot} from "react-dom/client";
import {MemoryRouter} from "react-router";
import {User} from "../../components/User";
import {AUTHORITIES} from "../../utils/UserRole";

vi.mock("../../api", () => ({deleteUser: vi.fn()}));

const nowInSeconds = Math.floor(Date.now() / 1000);
const userRole = (id, name, endDate) => ({
    authority: AUTHORITIES.MANAGER, endDate, role: {id, name, description: name, applicationMaps: []}
});

let root;
let container;

const renderUser = async other => {
    const user = {
        id: 1,
        name: "John Doe",
        userRoles: [
            userRole(1, "Expired role", nowInSeconds - 60),
            userRole(2, "Future role", nowInSeconds + 60 * 60),
            userRole(3, "Endless role", null)
        ]
    };
    const currentUser = other ? {id: 2, superUser: true} : user;
    await act(async () => root.render(
        <MemoryRouter>
            <User user={user} other={other} config={{}} currentUser={currentUser}/>
        </MemoryRouter>));
    return Array.from(container.querySelectorAll(".role-card h3")).map(element => element.textContent);
};

describe("User", () => {

    beforeEach(() => {
        globalThis.IS_REACT_ACT_ENVIRONMENT = true;
        container = document.createElement("div");
        document.body.appendChild(container);
        root = createRoot(container);
    });

    afterEach(async () => {
        await act(async () => root.unmount());
        document.body.innerHTML = "";
    });

    it("Hides the expired roles on the profile of the current user", async () => {
        expect(await renderUser(false)).toEqual(["Future role", "Endless role"]);
    });

    it("Shows the expired roles on the profile of another user", async () => {
        expect(await renderUser(true)).toEqual(["Expired role", "Future role", "Endless role"]);
    });
});
