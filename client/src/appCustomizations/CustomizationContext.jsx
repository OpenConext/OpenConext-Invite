import React, {createContext, isValidElement, useContext} from "react";

export const AppCustomizationContext = createContext({
    appLogo: undefined,
    footerLogo: undefined,
});

export const CustomizationContextProvider = ({appCustomization, children}) => (
    <AppCustomizationContext.Provider value={appCustomization}>
        {children}
    </AppCustomizationContext.Provider>
);

export const useCustomization = () => useContext(AppCustomizationContext);

const altFromDefault = children =>
    isValidElement(children) && children.type === "img" && typeof children.props.alt === "string" ? children.props.alt : "";

const isIntrinsicTag = type => /^[a-z][a-z0-9-]*$/.test(type);

// Customization modules written for SVGR do `<Logo/>` on an svg import. When that import is served as a URL
// instead of a component, React would use the URL as tag name and throw an InvalidCharacterError.
const svgImportElement = (node, alt) => {
    if (!isValidElement(node) || typeof node.type !== "string" || isIntrinsicTag(node.type)) {
        return node;
    }
    return <img src={node.type} alt={alt}/>;
};

export const OverridableComponent = ({appCustomizationReactNodeKey, children}) => {
    const override = useCustomization()[appCustomizationReactNodeKey];
    // `undefined` is the only "no override" value. `null` clears the slot.
    if (override === undefined || override instanceof Promise) {
        return children;
    }
    return svgImportElement(override, altFromDefault(children));
};
