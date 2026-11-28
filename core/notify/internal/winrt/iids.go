package winrt

import "github.com/go-ole/go-ole"

// WinRT runtime class names.
const (
	ClassXmlDocument              = "Windows.Data.Xml.Dom.XmlDocument"
	ClassPropertyValue            = "Windows.Foundation.PropertyValue"
	ClassToastNotification        = "Windows.UI.Notifications.ToastNotification"
	ClassToastNotificationManager = "Windows.UI.Notifications.ToastNotificationManager"
)

// WinRT interface identifiers (IIDs) verified against Windows SDK IDL/headers:
//   - windows.data.xml.dom.idl / windows.data.xml.dom.h
//   - windows.foundation.idl / windows.foundation.h
//   - windows.ui.notifications.idl / windows.ui.notifications.h
const (
	IIDStringIXmlDocument                     = "{f7f3a506-1e87-42d6-bcfb-b8c809fa5494}"
	IIDStringIXmlDocumentIO                   = "{6cd0e74e-ee65-4489-9ebf-ca43e87ba637}"
	IIDStringIPropertyValueStatics            = "{629bdbc8-d932-4ff4-96b9-8d96c5c1e858}"
	IIDStringIReferenceDateTime               = "{5541d8a7-497c-5aa4-86fc-7713adbf2a2c}"
	IIDStringIToastNotificationFactory        = "{04124b20-82c6-4229-b109-fd9ed4662b53}"
	IIDStringIToastNotification               = "{997e2675-059e-4e60-8b06-1760917c8b80}"
	IIDStringIToastNotification2              = "{9dfb9fd1-143a-490e-90bf-b9fba7132de7}"
	IIDStringIToastNotificationManagerStatics = "{50ac103f-d235-4598-bbef-98fe4d1a3ad4}"
	IIDStringIToastNotificationManagerStat2   = "{7ab93c52-0e48-4750-ba9d-1a4113981847}"
	IIDStringIToastNotifier                   = "{75927b93-03f3-41ec-91d3-6e5bac1b38e7}"
	IIDStringIToastNotificationHistory        = "{5caddc63-01d3-4c97-986f-0533483fee14}"
)

var (
	iidIXmlDocument                     = ole.NewGUID(IIDStringIXmlDocument)
	iidIXmlDocumentIO                   = ole.NewGUID(IIDStringIXmlDocumentIO)
	iidIPropertyValueStatics            = ole.NewGUID(IIDStringIPropertyValueStatics)
	iidIReferenceDateTime               = ole.NewGUID(IIDStringIReferenceDateTime)
	iidIToastNotificationFactory        = ole.NewGUID(IIDStringIToastNotificationFactory)
	iidIToastNotification2              = ole.NewGUID(IIDStringIToastNotification2)
	iidIToastNotificationManagerStatics = ole.NewGUID(IIDStringIToastNotificationManagerStatics)
	iidIToastNotificationManagerStat2   = ole.NewGUID(IIDStringIToastNotificationManagerStat2)
)
