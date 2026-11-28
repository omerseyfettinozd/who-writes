//go:build windows

package winrt

import (
	"syscall"
	"unsafe"

	"github.com/go-ole/go-ole"
)

// XmlDocument represents a Windows.Data.Xml.Dom.IXmlDocument COM pointer.
type XmlDocument struct {
	ole.IInspectable
}

type iXmlDocumentIO struct {
	ole.IInspectable
}

type iXmlDocumentIOVtbl struct {
	ole.IInspectableVtbl
	LoadXml             uintptr
	LoadXmlWithSettings uintptr
	SaveToFileAsync     uintptr
}

func (v *iXmlDocumentIO) vtable() *iXmlDocumentIOVtbl {
	return (*iXmlDocumentIOVtbl)(unsafe.Pointer(v.RawVTable))
}

func (v *iXmlDocumentIO) loadXml(xmlContent string) error {
	hXML, err := NewHString(xmlContent)
	if err != nil {
		return err
	}
	defer DeleteHString(hXML)

	hr, _, _ := syscall.SyscallN(
		v.vtable().LoadXml,
		uintptr(unsafe.Pointer(v)),
		uintptr(hXML),
	)
	if hresultFailed(hr) {
		return hresultError("IXmlDocumentIO.LoadXml", hr)
	}
	return nil
}

// NewXmlDocument activates Windows.Data.Xml.Dom.XmlDocument and loads xmlContent.
// The caller must call Release() on the returned document.
func NewXmlDocument(xmlContent string) (*XmlDocument, error) {
	ins, err := RoActivateInstance(ClassXmlDocument)
	if err != nil {
		return nil, err
	}
	defer ins.Release()

	docIO, err := queryInterface[iXmlDocumentIO](&ins.IUnknown, iidIXmlDocumentIO)
	if err != nil {
		return nil, err
	}
	defer docIO.Release()

	if err := docIO.loadXml(xmlContent); err != nil {
		return nil, err
	}

	doc, err := queryInterface[XmlDocument](&ins.IUnknown, iidIXmlDocument)
	if err != nil {
		return nil, err
	}
	return doc, nil
}
