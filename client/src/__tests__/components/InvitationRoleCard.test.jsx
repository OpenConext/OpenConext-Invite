import {afterEach, describe, expect, it} from "vitest";
import {act} from "react";
import {createRoot} from "react-dom/client";
import {MemoryRouter} from "react-router";
import {InvitationRoleCard} from "../../components/InvitationRoleCard";

const role = {id: 1, value: 1, name: "Research", description: "Research desc"};

let root;
let container;

const renderCard = async applicationMaps => {
    container = document.createElement("div");
    document.body.appendChild(container);
    root = createRoot(container);
    await act(async () => root.render(
        <MemoryRouter><InvitationRoleCard role={role} index={0} applicationMaps={applicationMaps}/></MemoryRouter>));
};

describe("InvitationRoleCard", () => {

    afterEach(async () => {
        await act(async () => root.unmount());
        document.body.innerHTML = "";
    });

    it.each([[[]], [undefined]])("renders a role without applications: %j",async applicationMaps => {
        await renderCard(applicationMaps);

        expect(container.querySelector("h3").textContent).toEqual("Research");
    });

    it("renders the application name", async () => {
        await renderCard([{"name:en": "Wiki"}]);

        expect(container.querySelector(".user-role-info p").textContent).toEqual("Wiki");
    });
});
