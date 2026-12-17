import React from 'react';
import {App} from './pages/App';
import ReactDOM from 'react-dom/client';
import {CustomizationContextProvider} from "./appCustomizations/CustomizationContext";
import {appCustomization} from "./appCustomizations";
import {BrowserRouter, Route, Routes} from "react-router";
import {Toaster, TooltipProvider} from "@surfnet/curve-react";
import "@surfnet/curve-react/styles.css";
import "./tailwind.css";
import './index.scss';

const root = ReactDOM.createRoot(document.getElementById("app"));
root.render(
    <CustomizationContextProvider appCustomization={appCustomization}>
    <TooltipProvider>
        <BrowserRouter basename="/roles">
            <Routes>
                <Route path="/*" element={<App/>}/>
            </Routes>
        </BrowserRouter>
        <Toaster/>
    </TooltipProvider>
    </CustomizationContextProvider>
);
